"""JSON-логи в stdout (ТЗ 9.2, ML-6).

Одна строка — один JSON-объект: время, уровень, логгер, сообщение и, если есть,
``request_id``, ``model_version``, метод/путь/статус/длительность запроса.
Формат пригоден для Loki/ELK без парсинга регулярками.
"""

from __future__ import annotations

import json
import logging
import sys
from contextvars import ContextVar
from datetime import UTC, datetime
from typing import Any

__all__ = ["JsonFormatter", "configure_logging", "request_id_var"]

#: Идентификатор запроса, доступный любому логу внутри обработки запроса.
request_id_var: ContextVar[str] = ContextVar("keepsense_request_id", default="")

_EXTRA_FIELDS = (
    "method",
    "path",
    "status",
    "duration_ms",
    "model_version",
    "algorithm",
    "event",
    "count",
)


class JsonFormatter(logging.Formatter):
    """Форматирует запись лога как компактный JSON."""

    def format(self, record: logging.LogRecord) -> str:
        payload: dict[str, Any] = {
            "ts": datetime.now(UTC).isoformat(timespec="milliseconds").replace("+00:00", "Z"),
            "level": record.levelname,
            "logger": record.name,
            "message": record.getMessage(),
        }
        request_id = request_id_var.get()
        if request_id:
            payload["request_id"] = request_id
        for name in _EXTRA_FIELDS:
            value = getattr(record, name, None)
            if value is not None:
                payload[name] = value
        if record.exc_info:
            payload["exception"] = self.formatException(record.exc_info)
        return json.dumps(payload, ensure_ascii=False)


def configure_logging(level: str = "INFO") -> None:
    """Настраивает корневой логгер и uvicorn на JSON в stdout (идемпотентно)."""
    handler = logging.StreamHandler(sys.stdout)
    handler.setFormatter(JsonFormatter())
    root = logging.getLogger()
    root.handlers = [handler]
    root.setLevel(level.upper())
    for name in ("uvicorn", "uvicorn.error", "uvicorn.access"):
        uvicorn_logger = logging.getLogger(name)
        uvicorn_logger.handlers = [handler]
        uvicorn_logger.propagate = False
        uvicorn_logger.setLevel(level.upper())
