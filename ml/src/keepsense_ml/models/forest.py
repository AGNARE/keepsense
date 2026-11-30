"""``RANDOM_FOREST`` — случайный лес с калибровкой вероятностей (ТЗ 9.3).

Параметры по умолчанию: ``n_estimators=300, max_depth=6, min_samples_leaf=20,
n_jobs=-1, random_state=42``. Калибровка: ``CalibratedClassifierCV`` с
``isotonic`` при ≥ 1000 строк обучения, иначе ``sigmoid`` (cv=5).
"""

from __future__ import annotations

from typing import Any, ClassVar

import numpy as np
from numpy.typing import NDArray
from sklearn.ensemble import RandomForestClassifier

from keepsense_ml.models.base import BaseRiskModel, build_calibrated

__all__ = ["RandomForestModel"]


class RandomForestModel(BaseRiskModel):
    """Нелинейная модель: лес деревьев + калиброванный выход."""

    algorithm: ClassVar[str] = "RANDOM_FOREST"
    calibrated: ClassVar[bool] = True
    description_ru: ClassVar[str] = (
        "Случайный лес (300 деревьев, глубина 6) с калибровкой вероятностей: нелинейная модель."
    )

    def __init__(
        self,
        *,
        n_estimators: int = 300,
        max_depth: int = 6,
        min_samples_leaf: int = 20,
        random_state: int = 42,
        n_jobs: int = -1,
        calibration_method: str | None = None,
        baselines: dict[str, float] | None = None,
        feature_schema_version: int = 1,
    ) -> None:
        super().__init__(
            hyperparameters={
                "n_estimators": int(n_estimators),
                "max_depth": int(max_depth),
                "min_samples_leaf": int(min_samples_leaf),
                "random_state": int(random_state),
                "n_jobs": int(n_jobs),
                "calibration_method": calibration_method,
            },
            baselines=baselines,
            feature_schema_version=feature_schema_version,
        )
        self._n_estimators = int(n_estimators)
        self._max_depth = int(max_depth)
        self._min_samples_leaf = int(min_samples_leaf)
        self._random_state = int(random_state)
        self._n_jobs = int(n_jobs)
        self._calibration_method = calibration_method
        self._inference_prepared = False

    def _build_estimator(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Any:
        forest = RandomForestClassifier(
            n_estimators=self._n_estimators,
            max_depth=self._max_depth,
            min_samples_leaf=self._min_samples_leaf,
            random_state=self._random_state,
            n_jobs=self._n_jobs,
        )
        estimator, method, folds = build_calibrated(
            forest,
            n_rows=int(X.shape[0]),
            n_positive=int(y.sum()),
            method=self._calibration_method,
        )
        self._hyperparameters["calibration_method"] = method
        self._hyperparameters["calibration_cv"] = folds
        return estimator

    def prepare_for_inference(self) -> None:
        """Отключает потоки на инференсе: батч 200×8 строк слишком мелкий для них.

        ``n_jobs=-1`` из ТЗ 9.3 остаётся параметром обучения (он записан в
        паспорте). Замер на 5 калибровочных копиях по 300 деревьев: 0.77 с
        против 0.40 с при одном потоке, поэтому предсказание идёт без потоков.
        Результат от числа потоков не зависит.
        """
        if getattr(self, "_inference_prepared", False):
            return
        pipeline = self._estimator
        for calibrated in getattr(pipeline, "calibrated_classifiers_", []):
            estimator = getattr(calibrated, "estimator", None)
            if estimator is not None and hasattr(estimator, "n_jobs"):
                estimator.n_jobs = 1
        self._inference_prepared = True
