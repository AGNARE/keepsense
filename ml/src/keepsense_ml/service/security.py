"""Проверка ``X-Internal-Token`` (ТЗ 9.4, NFR-ML-INT-3).

Сравнение constant-time: сравниваются SHA-256 дайджесты значений, поэтому
время проверки не зависит ни от длины токена, ни от числа совпавших символов.
Токен читается только из окружения (``ML_INTERNAL_TOKEN``), в коде и логах его нет.
"""

from __future__ import annotations

import hashlib
import hmac
from typing import Annotated

from fastapi import Header, Request

from keepsense_ml.service.errors import ApiError

__all__ = ["require_internal_token", "token_digest", "tokens_match"]


def token_digest(value: str) -> bytes:
    """Дайджест токена фиксированной длины — для сравнения без утечки длины."""
    return hashlib.sha256(value.encode("utf-8")).digest()


def tokens_match(provided: str | None, expected: str | None) -> bool:
    """True, если токен совпадает с ожидаемым (constant-time)."""
    if not provided or not expected:
        return False
    return hmac.compare_digest(token_digest(provided), token_digest(expected))


def require_internal_token(
    request: Request,
    x_internal_token: Annotated[str | None, Header(alias="X-Internal-Token")] = None,
) -> None:
    """FastAPI-зависимость: 401 без валидного ``X-Internal-Token``.

    Если ``ML_INTERNAL_TOKEN`` не задан в окружении, закрыты **все** эндпоинты,
    кроме ``/v1/health``: сервис не должен случайно оказаться открытым.
    """
    settings = request.app.state.settings
    if not tokens_match(x_internal_token, settings.internal_token):
        detail = (
            "заголовок X-Internal-Token отсутствует или неверен"
            if settings.auth_configured
            else "ML_INTERNAL_TOKEN не настроен на сервисе"
        )
        raise ApiError(
            status_code=401,
            code="UNAUTHENTICATED",
            title="Не аутентифицирован",
            detail=detail,
        )
