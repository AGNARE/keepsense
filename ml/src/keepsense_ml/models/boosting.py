"""``GRADIENT_BOOSTING`` — градиентный бустинг с калибровкой (ТЗ 9.3).

Параметры по умолчанию: ``n_estimators=200, learning_rate=0.05, max_depth=3,
subsample=0.8, random_state=42``. Калибровка — как у леса:
``isotonic`` при ≥ 1000 строк обучения, иначе ``sigmoid`` (cv=5).
"""

from __future__ import annotations

from typing import Any, ClassVar

import numpy as np
from numpy.typing import NDArray
from sklearn.ensemble import GradientBoostingClassifier

from keepsense_ml.models.base import BaseRiskModel, build_calibrated

__all__ = ["GradientBoostingModel"]


class GradientBoostingModel(BaseRiskModel):
    """Нелинейная модель: бустинг деревьев + калиброванный выход."""

    algorithm: ClassVar[str] = "GRADIENT_BOOSTING"
    calibrated: ClassVar[bool] = True
    description_ru: ClassVar[str] = (
        "Градиентный бустинг (200 деревьев, lr=0.05, глубина 3) с калибровкой вероятностей."
    )

    def __init__(
        self,
        *,
        n_estimators: int = 200,
        learning_rate: float = 0.05,
        max_depth: int = 3,
        subsample: float = 0.8,
        random_state: int = 42,
        calibration_method: str | None = None,
        baselines: dict[str, float] | None = None,
        feature_schema_version: int = 1,
    ) -> None:
        super().__init__(
            hyperparameters={
                "n_estimators": int(n_estimators),
                "learning_rate": float(learning_rate),
                "max_depth": int(max_depth),
                "subsample": float(subsample),
                "random_state": int(random_state),
                "calibration_method": calibration_method,
            },
            baselines=baselines,
            feature_schema_version=feature_schema_version,
        )
        self._n_estimators = int(n_estimators)
        self._learning_rate = float(learning_rate)
        self._max_depth = int(max_depth)
        self._subsample = float(subsample)
        self._random_state = int(random_state)
        self._calibration_method = calibration_method

    def _build_estimator(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Any:
        booster = GradientBoostingClassifier(
            n_estimators=self._n_estimators,
            learning_rate=self._learning_rate,
            max_depth=self._max_depth,
            subsample=self._subsample,
            random_state=self._random_state,
        )
        estimator, method, folds = build_calibrated(
            booster,
            n_rows=int(X.shape[0]),
            n_positive=int(y.sum()),
            method=self._calibration_method,
        )
        self._hyperparameters["calibration_method"] = method
        self._hyperparameters["calibration_cv"] = folds
        return estimator
