"""Общий интерфейс алгоритмов риска (ТЗ 9.3).

Все четыре алгоритма реализуют ``RiskModel``: ``fit(X, y)``,
``predict_proba(X) -> float[]``, ``metadata()``. Вход — ровно 7 признаков в
порядке :data:`keepsense_ml.features.FEATURES`.

Базовый класс хранит «паспортные» данные, которые нужны объяснителю (ТЗ 9.5):
медианы обучающей выборки (``baselines``) и версию схемы признаков.
"""

from __future__ import annotations

import math
from abc import ABC, abstractmethod
from collections.abc import Sequence
from dataclasses import dataclass, field
from typing import Any, ClassVar, Protocol, Self

import numpy as np
from numpy.typing import NDArray

from keepsense_ml.features import FEATURES, FEATURE_SCHEMA_VERSION

__all__ = [
    "ALGORITHMS",
    "BaseRiskModel",
    "ModelMetadata",
    "RiskModel",
    "as_matrix",
    "build_calibrated",
    "median_of",
]

#: Коды алгоритмов из ТЗ 9.3. Порядок — для отчёта и выдачи /v1/models.
ALGORITHMS: tuple[str, ...] = ("LOGREG", "RANDOM_FOREST", "GRADIENT_BOOSTING", "RULES")


class RiskModel(Protocol):
    """Протокол алгоритма (ТЗ 9.3)."""

    algorithm: ClassVar[str]

    def fit(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Self:
        """Обучает модель и возвращает себя."""
        ...

    def predict_proba(self, X: NDArray[np.float64]) -> NDArray[np.float64]:
        """Вероятность положительного класса (ухода) для каждой строки."""
        ...

    def metadata(self) -> ModelMetadata:
        """Данные для паспорта модели."""
        ...


@dataclass(slots=True)
class ModelMetadata:
    """Паспортные свойства модели (без метрик — метрики считает обучение)."""

    algorithm: str
    calibrated: bool
    description_ru: str
    feature_names: tuple[str, ...] = FEATURES
    feature_schema_version: int = FEATURE_SCHEMA_VERSION
    baselines: dict[str, float] = field(default_factory=dict)
    hyperparameters: dict[str, Any] = field(default_factory=dict)


def as_matrix(
    X: NDArray[np.float64] | Sequence[Sequence[float]],
) -> NDArray[np.float64]:
    """Приводит вход к матрице ``N×7`` из конечных чисел.

    Один вектор (``7``,) превращается в одну строку: сервису удобно, а модель
    всегда получает двумерный массив.
    """
    matrix = np.asarray(X, dtype=np.float64)
    if matrix.ndim == 1:
        matrix = matrix.reshape(1, -1)
    if matrix.ndim != 2 or matrix.shape[1] != len(FEATURES):
        raise ValueError(f"ожидалась матрица N×{len(FEATURES)}, получено {matrix.shape}")
    if matrix.size and not np.isfinite(matrix).all():
        raise ValueError("признаки содержат NaN или бесконечность")
    return matrix


class BaseRiskModel(ABC):
    """Общая часть: медианы (baselines), проверки состояния, паспорт."""

    algorithm: ClassVar[str] = ""
    calibrated: ClassVar[bool] = False
    description_ru: ClassVar[str] = ""

    def __init__(
        self,
        *,
        hyperparameters: dict[str, Any] | None = None,
        baselines: dict[str, float] | None = None,
        feature_schema_version: int = FEATURE_SCHEMA_VERSION,
    ) -> None:
        self._hyperparameters: dict[str, Any] = dict(hyperparameters or {})
        self._baselines: dict[str, float] = {
            name: float(baselines[name]) for name in FEATURES if baselines and name in baselines
        }
        self._feature_schema_version = int(feature_schema_version)
        self._fitted = False
        self._estimator: Any = None

    # --- состояние -----------------------------------------------------
    @property
    def is_fitted(self) -> bool:
        return self._fitted

    @property
    def estimation_pipeline(self) -> Any:
        """Внутренний sklearn-оценщик (нужен тестам и анализу коэффициентов)."""
        if not self._fitted:
            raise RuntimeError(f"Модель {self.algorithm} не обучена")
        return self._estimator

    # --- обучение ------------------------------------------------------
    def fit(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Self:
        """Обучает оценщик и запоминает медианы признаков обучающей выборки."""
        matrix = as_matrix(X)
        labels = np.asarray(y, dtype=np.int8).reshape(-1)
        if labels.shape[0] != matrix.shape[0]:
            raise ValueError("число строк X и y не совпадает")
        if matrix.shape[0] < 2:
            raise ValueError("для обучения нужно минимум 2 строки")
        if np.min(labels) == np.max(labels):
            raise ValueError("в обучающей выборке присутствует только один класс")
        self._baselines = {
            name: float(np.median(matrix[:, i])) for i, name in enumerate(FEATURES)
        }
        self._estimator = self._build_estimator(matrix, labels)
        self._estimator.fit(matrix, labels)
        self._fitted = True
        self.prepare_for_inference()
        return self

    @abstractmethod
    def _build_estimator(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Any:
        """Создаёт необученный sklearn-оценщик по обучающей выборке.

        Параметры выборки нужны калибровке: метод и число фолдов зависят от
        размера и числа положительных примеров (ТЗ 9.3).
        """

    # --- предсказание --------------------------------------------------
    def predict_proba(self, X: NDArray[np.float64]) -> NDArray[np.float64]:
        """Вероятности по строкам матрицы; значения зажаты в ``[0, 1]``."""
        matrix = as_matrix(X)
        if not self._fitted:
            raise RuntimeError(f"Модель {self.algorithm} не обучена")
        probabilities = self._estimator.predict_proba(matrix)[:, 1]
        return np.clip(np.asarray(probabilities, dtype=np.float64), 0.0, 1.0)

    def predict_one(self, values: NDArray[np.float64]) -> float:
        """Вероятность для одного вектора признаков."""
        return float(self.predict_proba(values.reshape(1, -1))[0])

    # --- паспорт -------------------------------------------------------
    def baselines(self) -> dict[str, float]:
        """Медианы обучающей выборки (ТЗ 9.5); при их отсутствии — значения 5.1."""
        from keepsense_ml.features import FEATURE_DEFAULTS

        return {name: float(self._baselines.get(name, FEATURE_DEFAULTS[name])) for name in FEATURES}

    def baseline_vector(self) -> NDArray[np.float64]:
        values = self.baselines()
        return np.asarray([values[name] for name in FEATURES], dtype=np.float64)

    def metadata(self) -> ModelMetadata:
        return ModelMetadata(
            algorithm=self.algorithm,
            calibrated=self.calibrated,
            description_ru=self.description_ru,
            feature_names=FEATURES,
            feature_schema_version=self._feature_schema_version,
            baselines=self.baselines(),
            hyperparameters=dict(self._hyperparameters),
        )

    def extra_card_fields(self) -> dict[str, Any]:
        """Дополнительные поля паспорта (коэффициенты, веса правил)."""
        return {}

    def prepare_for_inference(self) -> None:
        """Хук для оптимизаций, не влияющих на результат (переопределяется по нужде)."""

    def __repr__(self) -> str:  # pragma: no cover - отладочное
        state = "fitted" if self._fitted else "not fitted"
        return f"<{type(self).__name__} algorithm={self.algorithm} {state}>"


def median_of(matrix: NDArray[np.float64]) -> dict[str, float]:
    """Медианы столбцов как словарь признак → значение (для внешних вызовов)."""
    values = [float(np.median(matrix[:, i])) for i in range(matrix.shape[1])]
    if any(not math.isfinite(value) for value in values):  # pragma: no cover - защита
        raise ValueError("медианы не определены: в данных NaN")
    return dict(zip(FEATURES, values, strict=True))


def build_calibrated(
    estimator: Any,
    n_rows: int,
    n_positive: int,
    *,
    method: str | None = None,
    cv: int = 5,
) -> tuple[Any, str, int]:
    """Оборачивает оценщик в ``CalibratedClassifierCV`` по правилам ТЗ 9.3.

    Метод: ``isotonic`` при ``n_rows >= 1000``, иначе ``sigmoid``. Число фолдов
    уменьшается, если положительных примеров меньше ``cv``: иначе стратификация
    не сможет положить хотя бы один положительный пример в каждый фолд.
    """
    from sklearn.calibration import CalibratedClassifierCV

    if n_positive < 2:
        raise ValueError("для калибровки нужно минимум 2 положительных примера")
    resolved_method = method or ("isotonic" if n_rows >= 1000 else "sigmoid")
    folds = max(2, min(cv, int(n_positive), max(2, n_rows // 2)))
    return (
        CalibratedClassifierCV(estimator=estimator, method=resolved_method, cv=folds),
        resolved_method,
        folds,
    )
