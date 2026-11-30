"""Ошибки ML-сервиса в духе RFC 7807 (ТЗ 6.6, 9.4).

Тело ошибки: ``type``, ``title``, ``status``, ``code``, ``detail`` (по-русски),
``requestId``; при валидации — ``errors: [{field, code, message}]``.

Коды, которые различает бэкенд:

====== ============================ =========================================
Код    HTTP                          Причина
====== ============================ =========================================
UNAUTHENTICATED 401                 нет/неверен ``X-Internal-Token``
VALIDATION_FAILED 422               признаки неполные или вне диапазонов 5.1
SCHEMA_MISMATCH 409                 чужая ``feature_schema_version``
INVALID_ALGORITHM 400               неизвестный код алгоритма
FORBIDDEN 403                       ``ML_TRAIN_ENABLED=false``
MODEL_NOT_AVAILABLE 503             нет артефакта модели
====== ============================ =========================================
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

__all__ = ["ApiError", "problem_body"]


@dataclass(slots=True)
class ApiError(Exception):
    """Исключение с HTTP-статусом, машинным кодом и русским описанием."""

    status_code: int
    code: str
    title: str
    detail: str
    errors: list[dict[str, str]] = field(default_factory=list)

    def __post_init__(self) -> None:
        super().__init__(self.detail)

    def as_problem(self, request_id: str) -> dict[str, Any]:
        """Тело ответа по конвенции Problem JSON."""
        return problem_body(
            status=self.status_code,
            code=self.code,
            title=self.title,
            detail=self.detail,
            request_id=request_id,
            errors=self.errors,
        )


def problem_body(
    *,
    status: int,
    code: str,
    title: str,
    detail: str,
    request_id: str,
    errors: list[dict[str, str]] | None = None,
) -> dict[str, Any]:
    """Собирает Problem JSON с обязательными полями (ТЗ 6.6)."""
    body: dict[str, Any] = {
        "type": f"https://keepsense.local/errors/{code.lower()}",
        "title": title,
        "status": status,
        "code": code,
        "detail": detail,
        "requestId": request_id,
    }
    if errors:
        body["errors"] = errors
    return body
