"""Настройки ML-сервиса (ТЗ 9.2, 9.4).

Все настройки читаются из переменных окружения один раз при создании
экземпляра :class:`Settings`. Секретов в коде нет: ``ML_INTERNAL_TOKEN``
обязателен для работы защищённых эндпоинтов, но его отсутствие не мешает
процессу стартовать — сервис отвечает 401 на всё, кроме ``/v1/health``
(это позволяет health-пробе и мониторингу увидеть, что токен не настроен).

Пример::

    ML_INTERNAL_TOKEN=change-me MODELS_DIR=/models uv run uvicorn \
        keepsense_ml.service.app:app --port 8001
"""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from functools import lru_cache
from pathlib import Path

#: Версия контракта признаков. Несовпадение с запросом → 409 SCHEMA_MISMATCH.
FEATURE_SCHEMA_VERSION = 1

#: Алгоритм по умолчанию (ТЗ 9.3, 9.7: «простота и интерпретируемость»).
DEFAULT_ALGORITHM = "LOGREG"

#: Каталог артефактов по умолчанию: ``<repo>/ml/models`` (ТЗ 9.7 — volume /models).
#: ``config.py`` лежит в ``ml/src/keepsense_ml/``, поэтому ``parents[2]`` — это ``ml/``.
DEFAULT_MODELS_DIR = Path(__file__).resolve().parents[2] / "models"

#: Каталог отчётов по умолчанию: ``<repo>/ml/reports``.
DEFAULT_REPORTS_DIR = Path(__file__).resolve().parents[2] / "reports"

_TRUE_VALUES = {"1", "true", "yes", "on"}
_FALSE_VALUES = {"0", "false", "no", "off", ""}


def _env_bool(name: str, default: bool) -> bool:
    """Читает булеву переменную окружения; неизвестное значение — ошибка конфигурации."""
    raw = os.environ.get(name)
    if raw is None:
        return default
    normalized = raw.strip().lower()
    if normalized in _TRUE_VALUES:
        return True
    if normalized in _FALSE_VALUES:
        return False
    raise ValueError(f"Переменная окружения {name}={raw!r} не является булевым значением")


def _env_path(name: str, default: Path) -> Path:
    """Читает путь из переменной окружения (относительный путь → от текущего каталога)."""
    raw = os.environ.get(name)
    if raw is None or not raw.strip():
        return default
    return Path(raw.strip()).expanduser().resolve()


@dataclass(frozen=True, slots=True)
class Settings:
    """Неизменяемая конфигурация ML-сервиса."""

    internal_token: str | None = None
    train_enabled: bool = False
    models_dir: Path = field(default_factory=lambda: DEFAULT_MODELS_DIR)
    reports_dir: Path = field(default_factory=lambda: DEFAULT_REPORTS_DIR)
    feature_schema_version: int = FEATURE_SCHEMA_VERSION
    default_algorithm: str = DEFAULT_ALGORITHM
    log_level: str = "INFO"

    def __post_init__(self) -> None:
        if self.feature_schema_version < 1:
            raise ValueError("FEATURE_SCHEMA_VERSION должен быть >= 1")
        if self.default_algorithm not in {"LOGREG", "RANDOM_FOREST", "GRADIENT_BOOSTING", "RULES"}:
            raise ValueError(f"Неизвестный алгоритм по умолчанию: {self.default_algorithm}")

    @property
    def auth_configured(self) -> bool:
        """True, если токен задан и непустой (иначе все защищённые вызовы → 401)."""
        return bool(self.internal_token and self.internal_token.strip())

    @classmethod
    def from_env(cls) -> Settings:
        """Собирает настройки из окружения (единственная точка чтения env)."""
        token = os.environ.get("ML_INTERNAL_TOKEN")
        return cls(
            internal_token=token if token and token.strip() else None,
            train_enabled=_env_bool("ML_TRAIN_ENABLED", default=False),
            models_dir=_env_path("MODELS_DIR", DEFAULT_MODELS_DIR),
            reports_dir=_env_path("REPORTS_DIR", DEFAULT_REPORTS_DIR),
            feature_schema_version=int(
                os.environ.get("FEATURE_SCHEMA_VERSION", FEATURE_SCHEMA_VERSION)
            ),
            default_algorithm=os.environ.get("ML_DEFAULT_ALGORITHM", DEFAULT_ALGORITHM).upper(),
            log_level=os.environ.get("ML_LOG_LEVEL", "INFO").upper(),
        )


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    """Настройки из окружения (кешируются: env читается один раз за процесс)."""
    return Settings.from_env()
