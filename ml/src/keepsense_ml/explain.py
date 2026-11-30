"""Объяснимость: вклад признака через замещение базовым значением (ТЗ 9.5).

Метод одинаков для всех четырёх алгоритмов::

    contribution_pp(i) = (P(x) − P(x с признаком i, заменённым на baseline_i)) × 100
    direction = UP, если contribution_pp > 0, иначе DOWN

``baseline_i`` — медиана признака на обучающей выборке из паспорта модели.
Возвращаются **все 7** признаков; топ-3 «повышающих» и топ-2 «снижающих»
отбирает бэкенд (ТЗ 9.5). Вклады не аддитивны: сумма ≠ P − P_baseline, и
интерфейс не должен это утверждать.

Предсказания считаются батчем: для ``n`` записей — один вызов ``predict_proba``
на ``8n`` строк, поэтому батч из 200 записей укладывается в бюджет ML-4.
"""

from __future__ import annotations

from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from typing import Any

import numpy as np
from numpy.typing import NDArray

from keepsense_ml.features import FEATURES
from keepsense_ml.models.base import RiskModel, as_matrix

__all__ = ["Factor", "explain_batch", "explain_one"]

#: Направление влияния: UP — признак повышает оценку, DOWN — понижает.
DIRECTION_UP = "UP"
DIRECTION_DOWN = "DOWN"


@dataclass(frozen=True, slots=True)
class Factor:
    """Вклад одного признака в пунктах вероятности."""

    feature: str
    value: float
    baseline: float
    contribution_pp: float
    direction: str

    def as_dict(self, *, contribution_digits: int = 6) -> dict[str, Any]:
        """Представление для API: коды признаков, без локализации (ТЗ 9.5)."""
        return {
            "feature": self.feature,
            "value": self.value,
            "baseline": self.baseline,
            "contribution_pp": round(self.contribution_pp, contribution_digits),
            "direction": self.direction,
        }


def _baseline_vector(
    model: RiskModel,
    baselines: Mapping[str, float] | Sequence[float] | NDArray[np.float64] | None,
) -> NDArray[np.float64]:
    """Приводит базовые значения к вектору порядка :data:`FEATURES`."""
    if baselines is None:
        resolver = getattr(model, "baselines", None)
        if not callable(resolver):
            raise ValueError("не переданы базовые значения, а модель их не хранит")
        mapping = resolver()
        return np.asarray([float(mapping[name]) for name in FEATURES], dtype=np.float64)
    if isinstance(baselines, Mapping):
        missing = [name for name in FEATURES if name not in baselines]
        if missing:
            raise ValueError(f"в базовых значениях нет признаков: {', '.join(missing)}")
        return np.asarray([float(baselines[name]) for name in FEATURES], dtype=np.float64)
    vector = np.asarray(baselines, dtype=np.float64).reshape(-1)
    if vector.size != len(FEATURES):
        raise ValueError(f"ожидалось {len(FEATURES)} базовых значений, получено {vector.size}")
    return vector


def explain_batch(
    model: RiskModel,
    X: NDArray[np.float64] | Sequence[Sequence[float]],
    baselines: Mapping[str, float] | Sequence[float] | NDArray[np.float64] | None = None,
) -> list[list[Factor]]:
    """Объясняет каждую строку матрицы; возвращает полный список из 7 факторов."""
    matrix = as_matrix(X)
    base = _baseline_vector(model, baselines)
    n_rows = matrix.shape[0]
    if n_rows == 0:
        return []

    stack = [matrix]
    for index in range(len(FEATURES)):
        variant = matrix.copy()
        variant[:, index] = base[index]
        stack.append(variant)
    predictions = np.asarray(model.predict_proba(np.vstack(stack)), dtype=np.float64).reshape(-1)
    if predictions.size != n_rows * (len(FEATURES) + 1):  # pragma: no cover - инвариант
        raise RuntimeError("модель вернула неожиданное число предсказаний")

    reference = predictions[:n_rows]
    explanations: list[list[Factor]] = []
    for row in range(n_rows):
        factors: list[Factor] = []
        for index, name in enumerate(FEATURES):
            occluded = predictions[(index + 1) * n_rows + row]
            contribution = float((reference[row] - occluded) * 100.0)
            if contribution == 0.0:
                contribution = 0.0  # убираем -0.0, чтобы JSON был каноническим
            factors.append(
                Factor(
                    feature=name,
                    value=float(matrix[row, index]),
                    baseline=float(base[index]),
                    contribution_pp=contribution,
                    direction=DIRECTION_UP if contribution > 0.0 else DIRECTION_DOWN,
                )
            )
        explanations.append(factors)
    return explanations


def explain_one(
    model: RiskModel,
    values: NDArray[np.float64] | Sequence[float],
    baselines: Mapping[str, float] | Sequence[float] | NDArray[np.float64] | None = None,
) -> list[Factor]:
    """Объясняет один вектор признаков."""
    return explain_batch(model, np.asarray(values, dtype=np.float64).reshape(1, -1), baselines)[0]
