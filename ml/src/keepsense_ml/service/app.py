"""FastAPI-приложение ML-сервиса (ТЗ 9.4).

Эндпоинты ``/v1``:

- ``GET  /v1/health``  — без токена, статус и версии моделей;
- ``GET  /v1/models``  — паспорта моделей;
- ``POST /v1/score``   — батч до 200 записей: вероятность + 7 факторов;
- ``POST /v1/train``   — только при ``ML_TRAIN_ENABLED=true``;
- ``GET  /v1/metrics`` — метрики Prometheus.

Сервис не знает пользователей, ролей и порогов: только признаки и модели.
"""

from __future__ import annotations

import logging
import re
import threading
import time
import uuid
from typing import Any

import numpy as np
from fastapi import APIRouter, Depends, FastAPI, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from numpy.typing import NDArray
from prometheus_client import CONTENT_TYPE_LATEST, generate_latest
from prometheus_fastapi_instrumentator import Instrumentator
from pydantic import BaseModel, Field
from starlette.middleware.base import BaseHTTPMiddleware, RequestResponseEndpoint
from starlette.responses import Response as StarletteResponse

from keepsense_ml import __version__
from keepsense_ml.config import Settings, get_settings
from keepsense_ml.explain import explain_batch
from keepsense_ml.features import FEATURE_SCHEMA_VERSION, to_vector, validate_features
from keepsense_ml.models import ALGORITHMS, ModelArtifact, ModelNotAvailable, Registry
from keepsense_ml.service.errors import ApiError, problem_body
from keepsense_ml.service.logging_config import configure_logging, request_id_var
from keepsense_ml.service.security import require_internal_token
from keepsense_ml.train import TrainRequest, resolve_algorithms, run_training

__all__ = ["app", "create_app"]

logger = logging.getLogger("keepsense_ml.service")

#: Допустимые символы ``X-Request-Id`` (защита логов от инъекций).
_REQUEST_ID_PATTERN = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")

#: Лимит батча (ТЗ 9.4: «пакет до 200»).
MAX_BATCH = 200


# ---------------------------------------------------------------------------
# Схемы запросов и ответов
# ---------------------------------------------------------------------------
class HealthResponse(BaseModel):
    """``GET /v1/health``: статус и версии загруженных моделей."""

    status: str = "UP"
    models: dict[str, str] = Field(default_factory=dict)


class ModelInfo(BaseModel):
    """Блок ``model`` в ответе скоринга (ТЗ 9.4)."""

    algorithm: str
    version: str
    data_origin: str
    calibrated: bool


class FactorResponse(BaseModel):
    """Вклад одного признака; коды без локализации (ТЗ 9.5)."""

    feature: str
    value: float
    baseline: float
    contribution_pp: float
    direction: str


class ScoreItem(BaseModel):
    """Одна запись батча: ссылка бэкенда и 7 признаков."""

    ref: str = Field(min_length=1, max_length=200)
    features: dict[str, Any]


class ScoreRequest(BaseModel):
    """Тело ``POST /v1/score`` (ТЗ 9.4)."""

    feature_schema_version: int
    algorithm: str | None = None
    items: list[ScoreItem] = Field(min_length=1, max_length=MAX_BATCH)


class ScoreResult(BaseModel):
    """Результат по одной записи."""

    ref: str
    probability: float
    factors: list[FactorResponse]


class ScoreResponse(BaseModel):
    """Ответ ``POST /v1/score``: модель + результаты."""

    model: ModelInfo
    results: list[ScoreResult]


class TrainPayload(BaseModel):
    """Тело ``POST /v1/train`` (ТЗ 9.4)."""

    algorithm: str = "ALL"
    source: str = "synthetic"
    n: int = Field(default=5000, ge=200, le=200_000)
    seed: int = 42


# ---------------------------------------------------------------------------
# Middleware: X-Request-Id и структурированный лог каждого ответа
# ---------------------------------------------------------------------------
def _sanitize_request_id(value: str | None) -> str:
    """Принимает корректный ``X-Request-Id``, иначе генерирует новый."""
    if value and _REQUEST_ID_PATTERN.match(value):
        return value
    return uuid.uuid4().hex


class RequestContextMiddleware(BaseHTTPMiddleware):
    """Проставляет ``X-Request-Id`` и логирует каждый ответ с версией модели."""

    async def dispatch(
        self, request: Request, call_next: RequestResponseEndpoint
    ) -> StarletteResponse:
        request_id = _sanitize_request_id(request.headers.get("X-Request-Id"))
        request.state.request_id = request_id
        request.state.model_version = None
        token = request_id_var.set(request_id)
        started = time.perf_counter()
        try:
            response = await call_next(request)
        except Exception:
            logger.exception(
                "http_request_failed",
                extra={
                    "request_id": request_id,
                    "method": request.method,
                    "path": request.url.path,
                    "duration_ms": round((time.perf_counter() - started) * 1000, 3),
                },
            )
            request_id_var.reset(token)
            raise
        duration_ms = round((time.perf_counter() - started) * 1000, 3)
        response.headers["X-Request-Id"] = request_id
        logger.info(
            "http_request",
            extra={
                "request_id": request_id,
                "method": request.method,
                "path": request.url.path,
                "status": response.status_code,
                "duration_ms": duration_ms,
                "model_version": request.state.model_version,
            },
        )
        request_id_var.reset(token)
        return response


def _request_id(request: Request) -> str:
    return str(getattr(request.state, "request_id", "") or request_id_var.get() or "")


def _error_response(
    request: Request,
    *,
    status: int,
    code: str,
    title: str,
    detail: str,
    errors: list[dict[str, str]] | None = None,
) -> JSONResponse:
    """Ответ с Problem JSON и ``X-Request-Id`` (дублируется middleware)."""
    return JSONResponse(
        status_code=status,
        content=problem_body(
            status=status,
            code=code,
            title=title,
            detail=detail,
            request_id=_request_id(request),
            errors=errors,
        ),
        headers={"X-Request-Id": _request_id(request)},
    )


# ---------------------------------------------------------------------------
# Маршруты
# ---------------------------------------------------------------------------
def _resolve_algorithm(raw: str | None, settings: Settings) -> str:
    """Код алгоритма из запроса (или алгоритм по умолчанию) → валидный код."""
    code = (raw or settings.default_algorithm).strip().upper()
    if code not in ALGORITHMS:
        raise ApiError(
            status_code=400,
            code="INVALID_ALGORITHM",
            title="Неизвестный алгоритм",
            detail=f"поддерживаются: {', '.join(ALGORITHMS)}",
        )
    return code


def _load_artifact(registry: Registry, algorithm: str) -> ModelArtifact:
    """Загружает актуальную модель; отсутствие артефакта → 503."""
    try:
        return registry.load(algorithm)
    except ModelNotAvailable as exc:
        raise ApiError(
            status_code=503,
            code="MODEL_NOT_AVAILABLE",
            title="Модель недоступна",
            detail=str(exc),
        ) from exc


def create_app(settings: Settings | None = None) -> FastAPI:
    """Создаёт приложение; ``settings`` позволяет подменить окружение в тестах."""
    resolved = settings or get_settings()
    configure_logging(resolved.log_level)

    app = FastAPI(
        title="KeepSense ML",
        version=__version__,
        description="Вероятность ухода и вклад признаков (ТЗ, раздел 9)",
    )
    app.state.settings = resolved
    app.state.registry = Registry(resolved.models_dir)
    app.state.train_lock = threading.Lock()

    app.add_middleware(RequestContextMiddleware)
    Instrumentator(excluded_handlers=["/v1/health", "/v1/metrics"]).instrument(app)

    router = APIRouter(prefix="/v1")
    token_guard = Depends(require_internal_token)

    @router.get("/health", response_model=HealthResponse)
    def health(request: Request) -> HealthResponse:
        """Статус сервиса; токен не требуется (проба живости, ТЗ 9.4)."""
        registry: Registry = request.app.state.registry
        return HealthResponse(status="UP", models=registry.available())

    @router.get("/models", dependencies=[token_guard])
    def list_models(request: Request) -> list[dict[str, Any]]:
        """Паспорта всех обученных моделей (ТЗ 9.4)."""
        registry: Registry = request.app.state.registry
        return registry.cards()

    @router.post("/score", response_model=ScoreResponse, dependencies=[token_guard])
    def score(payload: ScoreRequest, request: Request) -> ScoreResponse:
        """Скоринг батча: вероятность и полный список факторов (ТЗ 9.4, 9.5)."""
        app_settings: Settings = request.app.state.settings
        if payload.feature_schema_version != FEATURE_SCHEMA_VERSION:
            raise ApiError(
                status_code=409,
                code="SCHEMA_MISMATCH",
                title="Несовпадение версии схемы признаков",
                detail=(
                    f"сервис поддерживает feature_schema_version={FEATURE_SCHEMA_VERSION}, "
                    f"получено {payload.feature_schema_version}"
                ),
            )
        algorithm = _resolve_algorithm(payload.algorithm, app_settings)

        errors: list[dict[str, str]] = []
        vectors: list[NDArray[np.float64]] = []
        for index, item in enumerate(payload.items):
            row_errors = validate_features(item.features, field_prefix=f"items[{index}].features")
            errors.extend(error.as_dict() for error in row_errors)
            if not row_errors:
                vectors.append(to_vector(item.features))
        if errors:
            raise ApiError(
                status_code=422,
                code="VALIDATION_FAILED",
                title="Некорректные признаки",
                detail=f"проверьте поля: {len(errors)} ошибок в {len(payload.items)} записях",
                errors=errors,
            )

        registry: Registry = request.app.state.registry
        artifact = _load_artifact(registry, algorithm)
        matrix = np.vstack(vectors)
        probabilities = artifact.model.predict_proba(matrix)
        explanations = explain_batch(artifact.model, matrix, artifact.baselines)

        results = [
            ScoreResult(
                ref=item.ref,
                probability=round(float(probability), 6),
                factors=[FactorResponse(**factor.as_dict()) for factor in factors],
            )
            for item, probability, factors in zip(
                payload.items, probabilities, explanations, strict=True
            )
        ]
        request.state.model_version = f"{artifact.algorithm}:{artifact.version}"
        logger.info(
            "score_completed",
            extra={
                "algorithm": artifact.algorithm,
                "model_version": artifact.version,
                "count": len(results),
            },
        )
        return ScoreResponse(
            model=ModelInfo(
                algorithm=artifact.algorithm,
                version=artifact.version,
                data_origin=artifact.data_origin,
                calibrated=artifact.calibrated,
            ),
            results=results,
        )

    @router.post("/train", dependencies=[token_guard])
    def train(payload: TrainPayload, request: Request) -> dict[str, Any]:
        """Запускает обучение (только при ``ML_TRAIN_ENABLED=true``, ТЗ 9.4)."""
        app_settings: Settings = request.app.state.settings
        if not app_settings.train_enabled:
            raise ApiError(
                status_code=403,
                code="FORBIDDEN",
                title="Обучение запрещено",
                detail="ML_TRAIN_ENABLED=false: эндпоинт обучения выключен",
            )
        try:
            resolve_algorithms(payload.algorithm)
        except ValueError as exc:
            raise ApiError(
                status_code=400,
                code="INVALID_ALGORITHM",
                title="Неизвестный алгоритм",
                detail=str(exc),
            ) from exc

        lock: threading.Lock = request.app.state.train_lock
        if not lock.acquire(blocking=False):
            raise ApiError(
                status_code=409,
                code="TRAIN_IN_PROGRESS",
                title="Обучение уже выполняется",
                detail="дождитесь завершения текущего запуска",
            )
        try:
            training_request = TrainRequest(
                algorithm=payload.algorithm,
                source=payload.source,
                n=payload.n,
                seed=payload.seed,
                models_dir=app_settings.models_dir,
                reports_dir=app_settings.reports_dir,
                requested_by="API",
            )
            cards = run_training(training_request)
        except ValueError as exc:
            raise ApiError(
                status_code=400,
                code="VALIDATION_FAILED",
                title="Некорректные параметры обучения",
                detail=str(exc),
            ) from exc
        finally:
            lock.release()

        registry: Registry = request.app.state.registry
        registry.invalidate()
        logger.info("training_completed", extra={"count": len(cards)})
        return {"models": cards, "count": len(cards)}

    @router.get("/metrics", include_in_schema=False, dependencies=[token_guard])
    def metrics() -> Response:
        """Метрики Prometheus (ТЗ 9.2); закрыты токеном, как и остальные /v1."""
        return Response(content=generate_latest(), media_type=CONTENT_TYPE_LATEST)

    app.include_router(router)

    @app.exception_handler(ApiError)
    async def api_error_handler(request: Request, exc: ApiError) -> JSONResponse:
        logger.warning(
            "api_error",
            extra={"event": exc.code, "path": request.url.path, "status": exc.status_code},
        )
        return _error_response(
            request,
            status=exc.status_code,
            code=exc.code,
            title=exc.title,
            detail=exc.detail,
            errors=exc.errors,
        )

    @app.exception_handler(RequestValidationError)
    async def validation_error_handler(
        request: Request, exc: RequestValidationError
    ) -> JSONResponse:
        errors = [
            {
                "field": ".".join(str(part) for part in error.get("loc", ())),
                "code": "INVALID",
                "message": str(error.get("msg", "некорректное значение")),
            }
            for error in exc.errors()
        ]
        return _error_response(
            request,
            status=422,
            code="VALIDATION_FAILED",
            title="Некорректный запрос",
            detail=f"тело запроса не прошло валидацию: {len(errors)} ошибок",
            errors=errors,
        )

    @app.exception_handler(Exception)
    async def unhandled_error_handler(  # pragma: no cover - аварийный путь
        request: Request, exc: Exception
    ) -> JSONResponse:
        logger.exception("unhandled_error", extra={"path": request.url.path})
        return _error_response(
            request,
            status=500,
            code="INTERNAL_ERROR",
            title="Внутренняя ошибка",
            detail="ML-сервис не смог обработать запрос",
        )

    logger.info(
        "app_created",
        extra={
            "event": "startup",
            "path": str(resolved.models_dir),
            "count": len(app.state.registry.available()),
        },
    )
    return app


app = create_app()
