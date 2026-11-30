"""Алгоритмы и объяснения: инварианты (ТЗ 9.3, 9.5, 9.8; ML-2)."""

from __future__ import annotations

import math

import numpy as np
import pytest
from hypothesis import HealthCheck, given, settings
from hypothesis import strategies as st

from _strategies import as_vector, feature_dicts
from keepsense_ml.explain import explain_one
from keepsense_ml.features import FEATURE_RANGES, FEATURES
from keepsense_ml.models import ALGORITHMS, ModelArtifact
from keepsense_ml.models.rules import RULES_WEIGHTS, rules_probability_one

TYPICAL = (0.8, 1.3, 45.0, 9.0, 0.4, 0.5, 0.2)

#: Признаки, у которых «плохо» — это высокое значение (ТЗ 9.8).
WORSE_WHEN_HIGHER = {"workload_index", "missed_1on1_ratio", "overtime_ratio"}


def _clamp(value: float) -> float:
    return min(max(value, 0.0), 1.0)


# --- RULES: эталонные значения и свойства ---------------------------------
def test_algorithms_order_matches_tz() -> None:
    assert ALGORITHMS == ("LOGREG", "RANDOM_FOREST", "GRADIENT_BOOSTING", "RULES")
    assert abs(sum(RULES_WEIGHTS.values()) - 1.0) < 1e-12


def test_rules_reference_formula_is_independent() -> None:
    """Формула 9.8 пересчитана в тесте «руками», а не вызовом реализации."""
    salary, workload, kpi, tenure, satisfaction, missed, overtime = TYPICAL
    expected = (
        0.15 * _clamp((1.0 - salary) / 0.5)
        + 0.22 * _clamp((workload - 0.6) / 0.8)
        + 0.10 * _clamp((70.0 - kpi) / 50.0)
        + 0.08 * _clamp((18.0 - tenure) / 18.0)
        + 0.25 * _clamp((0.6 - satisfaction) / 0.6)
        + 0.10 * missed
        + 0.10 * _clamp(overtime / 0.3)
    )
    assert expected == pytest.approx(0.5425, abs=1e-12)
    assert rules_probability_one(np.asarray(TYPICAL)) == pytest.approx(expected, abs=1e-12)


def test_rules_extreme_vectors() -> None:
    minimum = np.asarray([0.3, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
    maximum = np.asarray([3.0, 2.0, 100.0, 600.0, 1.0, 1.0, 1.0])
    assert rules_probability_one(minimum) == pytest.approx(0.58, abs=1e-12)
    assert rules_probability_one(maximum) == pytest.approx(0.42, abs=1e-12)


def test_rules_is_not_calibrated(artifacts: dict[str, ModelArtifact]) -> None:
    artifact = artifacts["RULES"]
    assert artifact.calibrated is False
    assert artifact.model.metadata().calibrated is False


@settings(max_examples=80, deadline=None, suppress_health_check=[HealthCheck.too_slow])
@given(base=feature_dicts(), data=st.data())
def test_rules_monotone_for_every_feature(
    base: dict[str, float], data: st.DataObject
) -> None:
    """Рост «плохого» признака не уменьшает вероятность (ТЗ 9.8, ML-2)."""
    name = data.draw(st.sampled_from(FEATURES))
    low, high = FEATURE_RANGES[name]
    first = data.draw(st.floats(min_value=low, max_value=high, allow_nan=False))
    second = data.draw(st.floats(min_value=low, max_value=high, allow_nan=False))
    smaller, larger = sorted((first, second))

    smaller_features = dict(base)
    smaller_features[name] = smaller
    larger_features = dict(base)
    larger_features[name] = larger
    probability_smaller = rules_probability_one(np.asarray(as_vector(smaller_features)))
    probability_larger = rules_probability_one(np.asarray(as_vector(larger_features)))

    if name in WORSE_WHEN_HIGHER:
        assert probability_smaller <= probability_larger + 1e-12
    else:
        assert probability_larger <= probability_smaller + 1e-12


# --- вероятности всех алгоритмов -----------------------------------------
@settings(max_examples=40, deadline=None, suppress_health_check=[HealthCheck.too_slow])
@given(vector=feature_dicts())
def test_probability_is_always_in_unit_interval(
    artifacts: dict[str, ModelArtifact], vector: dict[str, float]
) -> None:
    values = np.asarray(as_vector(vector), dtype=np.float64)
    for algorithm, artifact in artifacts.items():
        probability = artifact.model.predict_one(values)
        assert math.isfinite(probability)
        assert 0.0 <= probability <= 1.0, f"{algorithm}: {probability}"


# --- LOGREG: знак вклада = знак коэффициента × отклонение -----------------
@settings(max_examples=60, deadline=None, suppress_health_check=[HealthCheck.too_slow])
@given(vector=feature_dicts())
def test_logreg_contribution_sign_matches_coefficient(
    artifacts: dict[str, ModelArtifact], vector: dict[str, float]
) -> None:
    artifact = artifacts["LOGREG"]
    model = artifact.model
    coefficients = model.coefficients()["standardized"]
    baselines = artifact.baselines
    factors = explain_one(
        model, np.asarray(as_vector(vector), dtype=np.float64), baselines
    )
    checked = 0
    for factor in factors:
        delta = factor.value - baselines[factor.feature]
        linear_effect = coefficients[factor.feature] * delta
        if abs(linear_effect) < 1e-9:
            continue
        assert np.sign(factor.contribution_pp) == np.sign(linear_effect)
        checked += 1
    # Хотя бы один признак должен отличаться от медианы на случайном векторе.
    assert checked > 0


# --- объяснения (ТЗ 9.5) --------------------------------------------------
def test_explanation_returns_all_seven_features(artifacts: dict[str, ModelArtifact]) -> None:
    for artifact in artifacts.values():
        factors = explain_one(
            artifact.model, np.asarray(TYPICAL), artifact.baselines
        )
        assert [factor.feature for factor in factors] == list(FEATURES)
        for factor in factors:
            assert factor.direction in {"UP", "DOWN"}
            assert (factor.direction == "UP") == (factor.contribution_pp > 0)
            assert factor.baseline == pytest.approx(artifact.baselines[factor.feature])
            assert factor.value == pytest.approx(TYPICAL[FEATURES.index(factor.feature)])


def test_rules_contribution_equals_occlusion_formula(
    artifacts: dict[str, ModelArtifact],
) -> None:
    artifact = artifacts["RULES"]
    values = np.asarray(TYPICAL, dtype=np.float64)
    probability = rules_probability_one(values)
    factors = explain_one(artifact.model, values, artifact.baselines)
    for index, name in enumerate(FEATURES):
        replaced = values.copy()
        replaced[index] = artifact.baselines[name]
        expected = (probability - rules_probability_one(replaced)) * 100.0
        assert factors[index].contribution_pp == pytest.approx(expected, abs=1e-12)


def test_explanation_does_not_claim_additivity(
    artifacts: dict[str, ModelArtifact],
) -> None:
    """Сумма вкладов не обязана равняться P − P_baseline (ТЗ 9.5).

    Тест фиксирует именно отсутствие гарантии: для нелинейных моделей равенство
    может не выполняться, и контракт на него не опирается.
    """
    artifact = artifacts["GRADIENT_BOOSTING"]
    factors = explain_one(
        artifact.model, np.asarray(TYPICAL), artifact.baselines
    )
    total = sum(factor.contribution_pp for factor in factors)
    baseline_vector = np.asarray(
        [artifact.baselines[name] for name in FEATURES], dtype=np.float64
    )
    difference = (
        artifact.model.predict_one(np.asarray(TYPICAL))
        - artifact.model.predict_one(baseline_vector)
    ) * 100.0
    assert abs(total - difference) < 100.0  # грубая граница: аддитивности нет


def test_explain_batch_matches_single_row(artifacts: dict[str, ModelArtifact]) -> None:
    from keepsense_ml.explain import explain_batch

    artifact = artifacts["LOGREG"]
    matrix = np.asarray(
        [
            TYPICAL,
            (0.5, 0.2, 90.0, 60.0, 0.9, 0.0, 0.0),
            (2.5, 1.9, 10.0, 3.0, 0.1, 1.0, 0.9),
        ]
    )
    batch = explain_batch(artifact.model, matrix, artifact.baselines)
    assert len(batch) == matrix.shape[0]
    for row, factors in enumerate(batch):
        single = explain_one(artifact.model, matrix[row], artifact.baselines)
        assert [factor.feature for factor in factors] == [factor.feature for factor in single]
        for left, right in zip(factors, single, strict=True):
            assert left.contribution_pp == pytest.approx(right.contribution_pp, abs=1e-12)
