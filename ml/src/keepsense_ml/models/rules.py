"""Алгоритм ``RULES`` — детерминированная эвристика (ТЗ 9.8).

Формулы должны совпадать с Java-реализацией (fallback бэкенда, NFR-ML-INT-2)
до 1e-9. Общие тест-векторы — ``docs/ml-contract/test-vectors.json``.

``probability = Σ вес × нормированный_признак``, веса в сумме дают 1,
значение лежит в ``[0, 1]``. Калибровки нет (``calibrated = false``).
"""

from __future__ import annotations

from typing import Any, ClassVar, Self

import numpy as np
from numpy.typing import NDArray

from keepsense_ml.features import FEATURES
from keepsense_ml.models.base import BaseRiskModel, as_matrix

__all__ = [
    "COMPONENT_BY_FEATURE",
    "RULES_PARAMETERS",
    "RULES_WEIGHTS",
    "RulesModel",
    "rules_components",
    "rules_probabilities",
]

#: Веса правил из ТЗ 9.8 (сумма = 1). Порядок — как в :data:`FEATURES`.
RULES_WEIGHTS: dict[str, float] = {
    "salary_ratio": 0.15,
    "workload_index": 0.22,
    "kpi_score": 0.10,
    "tenure_months": 0.08,
    "satisfaction": 0.25,
    "missed_1on1_ratio": 0.10,
    "overtime_ratio": 0.10,
}

#: Параметры нормировок из ТЗ 9.8: ``clamp((offset − x) / scale, 0, 1)`` для
#: «плохих при значении выше/ниже», либо ``clamp(x / scale, 0, 1)``.
#: Публикуются в test-vectors.json, чтобы Java-реализация не угадывала числа.
RULES_PARAMETERS: dict[str, dict[str, float]] = {
    "salary_gap": {"offset": 1.0, "scale": 0.5},
    "workload": {"offset": 0.6, "scale": 0.8},
    "low_kpi": {"offset": 70.0, "scale": 50.0},
    "short_tenure": {"offset": 18.0, "scale": 18.0},
    "low_satisfaction": {"offset": 0.6, "scale": 0.6},
    "missed_1on1_ratio": {"offset": 0.0, "scale": 1.0},
    "overtime_ratio": {"offset": 0.0, "scale": 0.3},
}

_WEIGHT_SUM_TOLERANCE = 1e-12

#: Соответствие «признак → имя нормированной компоненты» из формул 9.8.
COMPONENT_BY_FEATURE: dict[str, str] = {
    "salary_ratio": "salary_gap",
    "workload_index": "workload",
    "kpi_score": "low_kpi",
    "tenure_months": "short_tenure",
    "satisfaction": "low_satisfaction",
    "missed_1on1_ratio": "missed_1on1_ratio",
    "overtime_ratio": "overtime_ratio",
}

if abs(sum(RULES_WEIGHTS.values()) - 1.0) > _WEIGHT_SUM_TOLERANCE:  # pragma: no cover - инвариант
    raise AssertionError("веса RULES обязаны суммироваться в 1 (ТЗ 9.8)")


def _clamp(values: NDArray[np.float64], low: float = 0.0, high: float = 1.0) -> NDArray[np.float64]:
    return np.clip(values, low, high)


def rules_components(X: NDArray[np.float64]) -> dict[str, NDArray[np.float64]]:
    """Нормированные компоненты правил (каждая в ``[0, 1]``) — ТЗ 9.8."""
    matrix = as_matrix(X)
    col = {name: matrix[:, i] for i, name in enumerate(FEATURES)}
    return {
        # salary_gap = clamp((1 − salary_ratio) / 0.5, 0, 1)
        "salary_gap": _clamp((1.0 - col["salary_ratio"]) / 0.5),
        # workload = clamp((workload_index − 0.6) / 0.8, 0, 1)
        "workload": _clamp((col["workload_index"] - 0.6) / 0.8),
        # low_kpi = clamp((70 − kpi_score) / 50, 0, 1)
        "low_kpi": _clamp((70.0 - col["kpi_score"]) / 50.0),
        # short_tenure = clamp((18 − tenure_months) / 18, 0, 1)
        "short_tenure": _clamp((18.0 - col["tenure_months"]) / 18.0),
        # low_satisf = clamp((0.6 − satisfaction) / 0.6, 0, 1)
        "low_satisfaction": _clamp((0.6 - col["satisfaction"]) / 0.6),
        # missed = missed_1on1_ratio
        "missed_1on1_ratio": _clamp(col["missed_1on1_ratio"]),
        # overtime = clamp(overtime_ratio / 0.3, 0, 1)
        "overtime_ratio": _clamp(col["overtime_ratio"] / 0.3),
    }


def rules_probabilities(X: NDArray[np.float64]) -> NDArray[np.float64]:
    """Вероятности ``RULES`` без обучения — чистая функция признаков."""
    components = rules_components(X)
    total = np.zeros(as_matrix(X).shape[0], dtype=np.float64)
    for name, weight in RULES_WEIGHTS.items():
        total = total + weight * components[COMPONENT_BY_FEATURE[name]]
    return np.clip(total, 0.0, 1.0)


def rules_probability_one(values: NDArray[np.float64]) -> float:
    """Вероятность для одного вектора (используется тест-векторами)."""
    return float(rules_probabilities(np.asarray(values, dtype=np.float64).reshape(1, -1))[0])


class RulesModel(BaseRiskModel):
    """``RULES`` как модель: без обучения, с медианами для объяснений."""

    algorithm: ClassVar[str] = "RULES"
    calibrated: ClassVar[bool] = False
    description_ru: ClassVar[str] = (
        "Взвешенные правила: прозрачная эвристика, используется как fallback на стороне бэкенда."
    )

    def __init__(
        self,
        *,
        baselines: dict[str, float] | None = None,
        feature_schema_version: int = 1,
    ) -> None:
        super().__init__(
            hyperparameters={"weights": dict(RULES_WEIGHTS), "parameters": dict(RULES_PARAMETERS)},
            baselines=baselines,
            feature_schema_version=feature_schema_version,
        )

    def _build_estimator(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Any:
        # Обучения нет: метод существует только для совместимости с базовым классом.
        return None

    def fit(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Self:
        """Запоминает медианы выборки — больше ничего (ТЗ 9.3: «без обучения»)."""
        matrix = as_matrix(X)
        labels = np.asarray(y, dtype=np.int8).reshape(-1)
        if labels.shape[0] != matrix.shape[0]:
            raise ValueError("число строк X и y не совпадает")
        self._baselines = {
            name: float(np.median(matrix[:, i])) for i, name in enumerate(FEATURES)
        }
        self._fitted = True
        return self

    def predict_proba(self, X: NDArray[np.float64]) -> NDArray[np.float64]:
        return rules_probabilities(X)

    def extra_card_fields(self) -> dict[str, Any]:
        return {"rules_weights": dict(RULES_WEIGHTS), "rules_parameters": dict(RULES_PARAMETERS)}
