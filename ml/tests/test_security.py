"""Constant-time проверка токена (ТЗ 9.4, ML-5)."""

from __future__ import annotations

from fastapi.testclient import TestClient

from _data import AUTH_HEADERS, TOKEN
from keepsense_ml.service.security import token_digest, tokens_match


def test_equal_tokens_match() -> None:
    assert tokens_match("secret", "secret") is True


def test_different_tokens_do_not_match() -> None:
    assert tokens_match("secret", "secreT") is False
    assert tokens_match("secret", "secret ") is False
    assert tokens_match("secret", "secre") is False


def test_empty_or_missing_token_never_matches() -> None:
    assert tokens_match(None, "secret") is False
    assert tokens_match("", "secret") is False
    assert tokens_match("secret", None) is False
    assert tokens_match("secret", "") is False
    assert tokens_match(None, None) is False


def test_digest_is_fixed_length() -> None:
    assert len(token_digest("a")) == 32
    assert len(token_digest("a" * 10_000)) == 32


def test_health_stays_public_and_models_is_protected(client: TestClient) -> None:
    assert client.get("/v1/health").status_code == 200
    assert client.get("/v1/models").status_code == 401
    assert client.get("/v1/models", headers=AUTH_HEADERS).status_code == 200


def test_token_is_not_logged(client: TestClient, capsys: object) -> None:
    """Токен не должен попадать в логи даже при ошибке аутентификации."""
    client.get("/v1/models", headers={"X-Internal-Token": TOKEN})
    captured = capsys.readouterr()  # type: ignore[attr-defined]
    assert TOKEN not in captured.out
    assert TOKEN not in captured.err
