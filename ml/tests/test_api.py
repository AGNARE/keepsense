"""Контракт ``/v1``: форма ответа и коды ошибок (ТЗ 9.4; ML-1, ML-3)."""

from __future__ import annotations

from pathlib import Path

import numpy as np
import pytest
from fastapi.testclient import TestClient

from _data import AUTH_HEADERS, TOKEN, TYPICAL_FEATURES, score_payload
from keepsense_ml.config import Settings
from keepsense_ml.features import FEATURES
from keepsense_ml.models import ALGORITHMS
from keepsense_ml.models.rules import rules_probability_one
from keepsense_ml.service.app import create_app

CARD_FIELDS = (
    "algorithm",
    "version",
    "trained_at",
    "data_origin",
    "feature_schema_version",
    "calibrated",
    "metrics",
    "n_train",
    "n_test",
    "positive_rate",
    "baselines",
    "description_ru",
)


# --- health и аутентификация ----------------------------------------------
def test_health_needs_no_token(client: TestClient) -> None:
    response = client.get("/v1/health")
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "UP"
    assert set(body["models"]) == set(ALGORITHMS)
    assert response.headers["X-Request-Id"]


@pytest.mark.parametrize(
    ("method", "path", "body"),
    [
        ("get", "/v1/models", None),
        ("get", "/v1/metrics", None),
        ("post", "/v1/score", score_payload()),
        ("post", "/v1/train", {"algorithm": "RULES"}),
    ],
)
def test_missing_token_returns_401(
    client: TestClient, method: str, path: str, body: dict | None
) -> None:
    call = getattr(client, method)
    response = call(path, json=body) if body is not None else call(path)
    assert response.status_code == 401
    problem = response.json()
    assert problem["code"] == "UNAUTHENTICATED"
    assert problem["requestId"] == response.headers["X-Request-Id"]


def test_wrong_token_returns_401(client: TestClient) -> None:
    response = client.get("/v1/models", headers={"X-Internal-Token": "nope"})
    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHENTICATED"


def test_unconfigured_service_closes_everything(
    unconfigured_client: TestClient,
) -> None:
    assert unconfigured_client.get("/v1/health").status_code == 200
    response = unconfigured_client.get("/v1/models", headers={"X-Internal-Token": ""})
    assert response.status_code == 401
    assert "не настроен" in response.json()["detail"]


# --- /v1/models ------------------------------------------------------------
def test_models_returns_all_cards(client: TestClient) -> None:
    response = client.get("/v1/models", headers=AUTH_HEADERS)
    assert response.status_code == 200
    cards = response.json()
    assert [card["algorithm"] for card in cards] == list(ALGORITHMS)
    for card in cards:
        for field in CARD_FIELDS:
            assert field in card, f"{card['algorithm']}: нет поля {field}"
        assert card["data_origin"] == "SYNTHETIC"
        assert card["feature_schema_version"] == 1
        assert set(card["baselines"]) == set(FEATURES)
        assert 0.0 <= card["positive_rate"] <= 1.0


# --- /v1/score: контракт --------------------------------------------------
def test_score_response_shape(client: TestClient) -> None:
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload())
    assert response.status_code == 200
    body = response.json()
    assert set(body) == {"model", "results"}
    assert set(body["model"]) == {"algorithm", "version", "data_origin", "calibrated"}
    assert body["model"]["algorithm"] == "LOGREG"
    assert body["model"]["data_origin"] == "SYNTHETIC"
    assert isinstance(body["model"]["calibrated"], bool)

    result = body["results"][0]
    assert set(result) == {"ref", "probability", "factors"}
    assert result["ref"] == "emp-1"
    assert 0.0 <= result["probability"] <= 1.0

    factors = result["factors"]
    assert len(factors) == 7
    assert [factor["feature"] for factor in factors] == list(FEATURES)
    for factor in factors:
        assert set(factor) == {"feature", "value", "baseline", "contribution_pp", "direction"}
        assert factor["direction"] in {"UP", "DOWN"}
        assert isinstance(factor["contribution_pp"], float)
        assert factor["baseline"] != 0.0 or factor["feature"] == "missed_1on1_ratio"


def test_score_uses_default_algorithm_when_omitted(client: TestClient) -> None:
    payload = score_payload()
    payload.pop("algorithm")
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 200
    assert response.json()["model"]["algorithm"] == "LOGREG"


def test_score_rules_probability_matches_formula(client: TestClient) -> None:
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload("RULES"))
    assert response.status_code == 200
    body = response.json()
    expected = rules_probability_one(np.asarray([TYPICAL_FEATURES[name] for name in FEATURES]))
    assert body["results"][0]["probability"] == pytest.approx(expected, abs=1e-6)


def test_score_batch_of_200(client: TestClient) -> None:
    payload = {
        "feature_schema_version": 1,
        "algorithm": "RULES",
        "items": [
            {"ref": f"emp-{index}", "features": TYPICAL_FEATURES} for index in range(200)
        ],
    }
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 200
    results = response.json()["results"]
    assert len(results) == 200
    assert results[-1]["ref"] == "emp-199"


def test_score_factors_are_not_claimed_additive(client: TestClient) -> None:
    """Сумма вкладов не обязана равняться P − P_baseline (ТЗ 9.5) — контракт молчит."""
    body = client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload("LOGREG")).json()
    factors = body["results"][0]["factors"]
    total = sum(factor["contribution_pp"] for factor in factors)
    assert isinstance(total, float)


# --- ошибки ----------------------------------------------------------------
def test_422_lists_all_missing_features(client: TestClient) -> None:
    payload = score_payload(features={})
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 422
    problem = response.json()
    assert problem["code"] == "VALIDATION_FAILED"
    fields = {error["field"] for error in problem["errors"]}
    assert fields == {f"items[0].features.{name}" for name in FEATURES}
    assert {error["code"] for error in problem["errors"]} == {"MISSING"}


def test_422_reports_out_of_range_field(client: TestClient) -> None:
    features = dict(TYPICAL_FEATURES)
    features["kpi_score"] = 101.0
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload(features=features))
    assert response.status_code == 422
    errors = response.json()["errors"]
    assert errors[0]["field"] == "items[0].features.kpi_score"
    assert errors[0]["code"] == "OUT_OF_RANGE"


def test_422_reports_non_numeric_value(client: TestClient) -> None:
    features: dict[str, object] = dict(TYPICAL_FEATURES)
    features["satisfaction"] = "много"
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload(features=features))
    assert response.status_code == 422
    assert response.json()["errors"][0]["code"] == "NOT_A_NUMBER"


def test_422_for_too_large_batch(client: TestClient) -> None:
    payload = {
        "feature_schema_version": 1,
        "algorithm": "RULES",
        "items": [{"ref": str(index), "features": TYPICAL_FEATURES} for index in range(201)],
    }
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 422
    assert response.json()["code"] == "VALIDATION_FAILED"


def test_422_for_empty_batch(client: TestClient) -> None:
    payload = {"feature_schema_version": 1, "algorithm": "RULES", "items": []}
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 422
    assert response.json()["code"] == "VALIDATION_FAILED"


def test_409_for_foreign_schema_version(client: TestClient) -> None:
    payload = score_payload()
    payload["feature_schema_version"] = 2
    response = client.post("/v1/score", headers=AUTH_HEADERS, json=payload)
    assert response.status_code == 409
    problem = response.json()
    assert problem["code"] == "SCHEMA_MISMATCH"
    assert "feature_schema_version" in problem["detail"]


def test_400_for_unknown_algorithm(client: TestClient) -> None:
    response = client.post(
        "/v1/score", headers=AUTH_HEADERS, json=score_payload(algorithm="XGBOOST")
    )
    assert response.status_code == 400
    assert response.json()["code"] == "INVALID_ALGORITHM"


def test_503_when_artifact_is_missing(empty_client: TestClient) -> None:
    response = empty_client.post("/v1/score", headers=AUTH_HEADERS, json=score_payload("RULES"))
    assert response.status_code == 503
    problem = response.json()
    assert problem["code"] == "MODEL_NOT_AVAILABLE"
    assert "RULES" in problem["detail"]


def test_503_for_every_algorithm_when_nothing_trained(empty_client: TestClient) -> None:
    for algorithm in ALGORITHMS:
        response = empty_client.post(
            "/v1/score", headers=AUTH_HEADERS, json=score_payload(algorithm)
        )
        assert response.status_code == 503


def test_403_when_training_disabled(client: TestClient) -> None:
    response = client.post("/v1/train", headers=AUTH_HEADERS, json={"algorithm": "RULES"})
    assert response.status_code == 403
    assert response.json()["code"] == "FORBIDDEN"


# --- обучение через API ----------------------------------------------------
def test_train_endpoint_trains_and_serves(tmp_path: Path) -> None:
    app = create_app(
        Settings(
            internal_token=TOKEN,
            train_enabled=True,
            models_dir=tmp_path / "models",
            reports_dir=tmp_path / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as api:
        response = api.post(
            "/v1/train",
            headers=AUTH_HEADERS,
            json={"algorithm": "RULES", "source": "synthetic", "n": 200, "seed": 42},
        )
        assert response.status_code == 200, response.text
        body = response.json()
        assert body["count"] == 1
        assert body["models"][0]["algorithm"] == "RULES"

        health = api.get("/v1/health").json()
        assert "RULES" in health["models"]
        score = api.post("/v1/score", headers=AUTH_HEADERS, json=score_payload("RULES"))
        assert score.status_code == 200


def test_train_endpoint_rejects_unknown_algorithm(tmp_path: Path) -> None:
    app = create_app(
        Settings(
            internal_token=TOKEN,
            train_enabled=True,
            models_dir=tmp_path / "models",
            reports_dir=tmp_path / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as api:
        response = api.post(
            "/v1/train", headers=AUTH_HEADERS, json={"algorithm": "CATBOOST"}
        )
        assert response.status_code == 400
        assert response.json()["code"] == "INVALID_ALGORITHM"


# --- идентификатор запроса и метрики ---------------------------------------
def test_request_id_is_echoed(client: TestClient) -> None:
    response = client.get("/v1/health", headers={"X-Request-Id": "req-42"})
    assert response.headers["X-Request-Id"] == "req-42"


def test_invalid_request_id_is_replaced(client: TestClient) -> None:
    # Недопустимые символы (пробел, восклицательный знак) и превышение длины.
    invalid = "bad id!" * 40
    response = client.get("/v1/health", headers={"X-Request-Id": invalid})
    assert response.headers["X-Request-Id"] != invalid
    assert len(response.headers["X-Request-Id"]) == 32


def test_metrics_are_exposed_with_token(client: TestClient) -> None:
    client.get("/v1/health")
    response = client.get("/v1/metrics", headers=AUTH_HEADERS)
    assert response.status_code == 200
    assert "http_requests_total" in response.text
