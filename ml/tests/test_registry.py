"""Реестр моделей: версии, указатель, целостность артефактов (ТЗ 9.7)."""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

import numpy as np
import pytest

from keepsense_ml.features import FEATURES
from keepsense_ml.models import ModelNotAvailable, Registry
from keepsense_ml.models.registry import VERSION_PATTERN
from keepsense_ml.models.rules import RulesModel

BASELINES = {
    "salary_ratio": 1.0,
    "workload_index": 0.85,
    "kpi_score": 62.0,
    "tenure_months": 24.0,
    "satisfaction": 0.56,
    "missed_1on1_ratio": 0.15,
    "overtime_ratio": 0.11,
}

X_TRAIN = np.asarray(
    [
        [0.8, 1.2, 45.0, 9.0, 0.4, 0.5, 0.2],
        [1.1, 0.5, 80.0, 40.0, 0.8, 0.0, 0.0],
        [0.9, 1.6, 30.0, 3.0, 0.3, 0.8, 0.4],
        [1.3, 0.7, 95.0, 90.0, 0.9, 0.1, 0.05],
    ]
)
Y_TRAIN = np.asarray([0, 1, 0, 1], dtype=np.int8)


def make_card(**overrides: Any) -> dict[str, Any]:
    card: dict[str, Any] = {
        "algorithm": "RULES",
        "trained_at": "2026-11-30T00:00:00Z",
        "data_origin": "SYNTHETIC",
        "feature_schema_version": 1,
        "calibrated": False,
        "metrics": {"roc_auc": 0.65, "pr_auc": 0.3},
        "n_train": 4,
        "n_test": 2,
        "positive_rate": 0.5,
        "baselines": BASELINES,
        "description_ru": "тестовая модель",
    }
    card.update(overrides)
    return card


def make_model() -> RulesModel:
    model = RulesModel(baselines=BASELINES)
    model.fit(X_TRAIN, Y_TRAIN)
    return model


def test_save_creates_full_layout(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    artifact = registry.save(make_model(), make_card())
    assert VERSION_PATTERN.match(artifact.version)
    for name in ("model.joblib", "model_card.json", "features.json"):
        assert (artifact.directory / name).is_file()
    pointer = json.loads(
        (tmp_path / "models" / "RULES" / "current.json").read_text(encoding="utf-8")
    )
    assert pointer["version"] == artifact.version
    assert pointer["model_sha256"] == artifact.card["model_sha256"]

    features_payload = json.loads(
        (artifact.directory / "features.json").read_text(encoding="utf-8")
    )
    assert features_payload["features"] == list(FEATURES)
    assert features_payload["feature_schema_version"] == 1


def test_load_returns_working_model(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    model = make_model()
    artifact = registry.save(model, make_card())
    loaded = registry.current("RULES")
    assert loaded.version == artifact.version
    sample = np.asarray([[0.9, 1.4, 50.0, 12.0, 0.45, 0.3, 0.25]])
    np.testing.assert_allclose(loaded.model.predict_proba(sample), model.predict_proba(sample))
    assert loaded.baselines == BASELINES
    assert loaded.data_origin == "SYNTHETIC"


def test_versions_increment_within_day(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    first = registry.save(make_model(), make_card())
    second = registry.save(make_model(), make_card())
    assert first.version.split("-")[0] == second.version.split("-")[0]
    assert int(second.version.split("-")[1]) == int(first.version.split("-")[1]) + 1
    assert registry.current("RULES").version == second.version
    assert registry.versions("RULES")[0] == second.version


def test_missing_artifact_raises(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    with pytest.raises(ModelNotAvailable):
        registry.current("LOGREG")
    assert registry.available() == {}
    assert registry.cards() == []


def test_unknown_algorithm_is_rejected(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    with pytest.raises(ValueError):
        registry.current("CATBOOST")


def test_card_without_required_fields_is_rejected(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    card = make_card()
    del card["metrics"]
    with pytest.raises(ValueError, match="metrics"):
        registry.save(make_model(), card)


def test_card_algorithm_mismatch_is_rejected(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    with pytest.raises(ValueError):
        registry.save(make_model(), make_card(algorithm="LOGREG"))


def test_tampered_artifact_is_detected(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    artifact = registry.save(make_model(), make_card())
    model_path = artifact.directory / "model.joblib"
    model_path.write_bytes(model_path.read_bytes() + b"tampered")
    with pytest.raises(ModelNotAvailable, match="контрольная сумма"):
        registry.current("RULES")


def test_cache_is_invalidated_by_new_pointer(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    first = registry.save(make_model(), make_card())
    assert registry.current("RULES").version == first.version
    second = registry.save(make_model(), make_card())
    assert registry.current("RULES").version == second.version


def test_cards_are_sorted_by_algorithm_order(tmp_path: Path) -> None:
    registry = Registry(tmp_path / "models")
    registry.save(make_model(), make_card())
    cards = registry.cards()
    assert [card["algorithm"] for card in cards] == ["RULES"]
