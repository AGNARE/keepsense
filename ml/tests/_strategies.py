"""Стратегии hypothesis: валидные векторы признаков (ТЗ 5.1)."""

from __future__ import annotations

from typing import Any

from hypothesis import strategies as st

from keepsense_ml.features import FEATURE_RANGES, FEATURES


def float_in_range(name: str) -> st.SearchStrategy[float]:
    """Число в допустимом диапазоне признака (без NaN/бесконечностей)."""
    low, high = FEATURE_RANGES[name]
    return st.floats(min_value=low, max_value=high, allow_nan=False, allow_infinity=False)


@st.composite
def feature_dicts(draw: st.DrawFn) -> dict[str, float]:
    """Словарь из всех 7 признаков в допустимых диапазонах."""
    return {name: draw(float_in_range(name)) for name in FEATURES}


def as_vector(features: dict[str, Any]) -> list[float]:
    """Порядок признаков, зафиксированный контрактом."""
    return [float(features[name]) for name in FEATURES]
