"""Общие тест-векторы RULES: Python-сторона контракта (ТЗ 9.8, NFR-ML-INT-2).

Файл ``docs/ml-contract/test-vectors.json`` читается здесь и в Java-тесте
``RulesContractTest``. Допуск — 1e-9 (ТЗ требует 1e-6, тест строже).
"""

from __future__ import annotations

import importlib.util
import json
from pathlib import Path
from types import ModuleType
from typing import Any

import numpy as np
import pytest

from keepsense_ml.explain import explain_one
from keepsense_ml.features import FEATURE_RANGES, FEATURE_SCHEMA_VERSION, FEATURES
from keepsense_ml.models.rules import RulesModel, rules_probability_one

TOLERANCE = 1e-9
REPO_ROOT = Path(__file__).resolve().parents[2]
VECTORS_PATH = REPO_ROOT / "docs" / "ml-contract" / "test-vectors.json"
SCRIPT_PATH = Path(__file__).resolve().parents[1] / "scripts" / "generate_test_vectors.py"


def load_contract() -> dict[str, Any]:
    with VECTORS_PATH.open(encoding="utf-8") as stream:
        return json.load(stream)


def load_script() -> ModuleType:
    spec = importlib.util.spec_from_file_location("keepsense_test_vectors_script", SCRIPT_PATH)
    if spec is None or spec.loader is None:  # pragma: no cover - защита
        raise RuntimeError("не удалось загрузить скрипт тест-векторов")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def test_contract_file_exists_and_is_complete() -> None:
    contract = load_contract()
    assert contract["feature_schema_version"] == FEATURE_SCHEMA_VERSION
    assert contract["generated_by"] == "keepsense_ml"
    assert contract["algorithm"] == "RULES"
    assert contract["feature_order"] == list(FEATURES)
    assert len(contract["vectors"]) >= 25
    assert set(contract["rules_weights"]) == set(FEATURES)
    assert sum(contract["rules_weights"].values()) == pytest.approx(1.0, abs=1e-12)
    assert set(contract["baselines"]) == set(FEATURES)
    assert contract["tolerance"] == pytest.approx(1e-6)


def test_contract_vectors_are_unique_and_valid() -> None:
    contract = load_contract()
    identifiers = [vector["id"] for vector in contract["vectors"]]
    assert len(identifiers) == len(set(identifiers))
    for vector in contract["vectors"]:
        assert set(vector["features"]) == set(FEATURES)
        for name, value in vector["features"].items():
            low, high = FEATURE_RANGES[name]
            assert low <= value <= high, f"{vector['id']}.{name}={value}"
        assert 0.0 <= vector["expected_probability"] <= 1.0


def test_probabilities_match_python_implementation() -> None:
    contract = load_contract()
    for vector in contract["vectors"]:
        values = np.asarray([vector["features"][name] for name in FEATURES], dtype=np.float64)
        expected = vector["expected_probability"]
        actual = rules_probability_one(values)
        assert abs(actual - expected) <= TOLERANCE, f"{vector['id']}: {actual} != {expected}"


def test_contributions_match_occlusion() -> None:
    contract = load_contract()
    baselines = {name: float(value) for name, value in contract["baselines"].items()}
    model = RulesModel(baselines=baselines)
    for vector in contract["vectors"]:
        values = np.asarray([vector["features"][name] for name in FEATURES], dtype=np.float64)
        factors = explain_one(model, values, baselines)
        assert [factor.feature for factor in factors] == list(FEATURES)
        for factor in factors:
            expected = vector["expected_contributions"][factor.feature]
            assert abs(factor.contribution_pp - expected) <= TOLERANCE, (
                f"{vector['id']}.{factor.feature}: "
                f"{factor.contribution_pp} != {expected}"
            )
            assert (factor.direction == "UP") == (expected > 0), f"{vector['id']}: direction"


def test_contract_file_is_up_to_date() -> None:
    """Файл обязан совпадать с тем, что генерирует скрипт (защита от рассинхрона)."""
    script = load_script()
    payload = script.build_payload()
    assert script.render(payload) == VECTORS_PATH.read_text(encoding="utf-8")


def test_baselines_match_deployed_rules_artifact() -> None:
    """Базовые значения контракта совпадают с паспортом обученного RULES (если он есть).

    Если артефакта нет (чистый клон), проверка пропускается: тест-векторы
    самодостаточны, они читают baselines из файла.
    """
    pointer = REPO_ROOT / "ml" / "models" / "RULES" / "current.json"
    if not pointer.is_file():
        pytest.skip("артефакт RULES не обучен: запустите make train")
    contract = load_contract()
    card_path = REPO_ROOT / "ml" / "models" / "RULES" / json.loads(
        pointer.read_text(encoding="utf-8")
    )["version"] / "model_card.json"
    card = json.loads(card_path.read_text(encoding="utf-8"))
    for name in FEATURES:
        assert card["baselines"][name] == pytest.approx(contract["baselines"][name], abs=1e-6)
