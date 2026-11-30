"""Границы признаков и валидация (ТЗ 5.1, ML-1)."""

from __future__ import annotations

import math

import numpy as np
import pytest

from keepsense_ml.features import (
    FEATURE_RANGES,
    FEATURE_SCHEMA_VERSION,
    FEATURES,
    to_vector,
    validate_features,
    validate_vector,
)

EXPECTED_RANGES = {
    "salary_ratio": (0.3, 3.0),
    "workload_index": (0.0, 2.0),
    "kpi_score": (0.0, 100.0),
    "tenure_months": (0.0, 600.0),
    "satisfaction": (0.0, 1.0),
    "missed_1on1_ratio": (0.0, 1.0),
    "overtime_ratio": (0.0, 1.0),
}

VALID = {
    "salary_ratio": 0.8,
    "workload_index": 1.3,
    "kpi_score": 72.0,
    "tenure_months": 9.0,
    "satisfaction": 0.4,
    "missed_1on1_ratio": 0.5,
    "overtime_ratio": 0.2,
}


def test_feature_order_is_fixed() -> None:
    assert FEATURES == (
        "salary_ratio",
        "workload_index",
        "kpi_score",
        "tenure_months",
        "satisfaction",
        "missed_1on1_ratio",
        "overtime_ratio",
    )
    assert FEATURE_SCHEMA_VERSION == 1


def test_ranges_match_tz() -> None:
    assert FEATURE_RANGES == EXPECTED_RANGES


def test_valid_features_pass() -> None:
    assert validate_features(VALID) == []


def test_missing_features_are_listed() -> None:
    errors = validate_features({})
    assert [error.field for error in errors] == [f"features.{name}" for name in FEATURES]
    assert {error.code for error in errors} == {"MISSING"}


@pytest.mark.parametrize("value", [True, False, "0.5", None, [1.0], float("nan"), math.inf])
def test_non_numeric_values_are_rejected(value: object) -> None:
    features = dict(VALID)
    features["kpi_score"] = value
    errors = validate_features(features)
    assert len(errors) == 1
    assert errors[0].code == "NOT_A_NUMBER"
    assert errors[0].field == "features.kpi_score"


@pytest.mark.parametrize(
    ("name", "value", "valid"),
    [
        ("salary_ratio", 0.3, True),
        ("salary_ratio", 0.2999, False),
        ("salary_ratio", 3.0, True),
        ("salary_ratio", 3.0001, False),
        ("workload_index", 0.0, True),
        ("workload_index", 2.0, True),
        ("workload_index", 2.0001, False),
        ("kpi_score", 100.0, True),
        ("kpi_score", 100.1, False),
        ("tenure_months", 600.0, True),
        ("tenure_months", 600.5, False),
        ("satisfaction", 1.0, True),
        ("satisfaction", -0.01, False),
        ("missed_1on1_ratio", 1.0, True),
        ("overtime_ratio", 1.01, False),
    ],
)
def test_boundary_values(name: str, value: float, valid: bool) -> None:
    features = dict(VALID)
    features[name] = value
    errors = validate_features(features)
    assert (errors == []) is valid
    if not valid:
        assert errors[0].code == "OUT_OF_RANGE"
        assert errors[0].field == f"features.{name}"


def test_all_errors_are_collected_at_once() -> None:
    features = dict(VALID)
    features["salary_ratio"] = 5.0
    del features["kpi_score"]
    errors = {error.field: error.code for error in validate_features(features)}
    assert errors == {
        "features.salary_ratio": "OUT_OF_RANGE",
        "features.kpi_score": "MISSING",
    }


def test_to_vector_uses_contract_order() -> None:
    vector = to_vector(VALID)
    assert vector.dtype == np.float64
    assert vector.tolist() == [VALID[name] for name in FEATURES]


def test_validate_vector_length_and_values() -> None:
    assert validate_vector([1.0, 1.0, 50.0, 10.0, 0.5, 0.0, 0.0]) == []
    assert validate_vector([1.0])[0].code == "BAD_LENGTH"
    errors = validate_vector([1.0, 1.0, 50.0, 10.0, 0.5, 0.0, 2.0])
    assert [error.field for error in errors] == ["overtime_ratio"]
