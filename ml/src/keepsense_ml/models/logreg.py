"""``LOGREG`` — логистическая регрессия со стандартизацией (ТЗ 9.3).

Параметры по умолчанию: ``StandardScaler`` + ``LogisticRegression(penalty="l2",
C=1.0, max_iter=1000)``. Дополнительная калибровка не выполняется: модель уже
выдаёт калиброванные вероятности (``calibrated = false``).

Алгоритм по умолчанию для организации (ТЗ 9.7) — как самый интерпретируемый:
знак коэффициента объясняет направление влияния признака.
"""

from __future__ import annotations

from typing import Any, ClassVar

import numpy as np
import sklearn
from numpy.typing import NDArray
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import Pipeline, make_pipeline
from sklearn.preprocessing import StandardScaler

from keepsense_ml.features import FEATURES
from keepsense_ml.models.base import BaseRiskModel

__all__ = ["LogRegModel"]


def _sklearn_at_least(major: int, minor: int) -> bool:
    """Сравнивает версию scikit-learn с порогом (без упаковочных зависимостей)."""
    parts = sklearn.__version__.split(".")[:2]
    try:
        version = (int(parts[0]), int(parts[1]))
    except (IndexError, ValueError):  # pragma: no cover - экзотическая сборка
        return False
    return version >= (major, minor)


class LogRegModel(BaseRiskModel):
    """Логистическая регрессия L2 (``lbfgs``) поверх ``StandardScaler``."""

    algorithm: ClassVar[str] = "LOGREG"
    calibrated: ClassVar[bool] = False
    description_ru: ClassVar[str] = "Логистическая регрессия: простая и интерпретируемая модель."

    def __init__(
        self,
        *,
        C: float = 1.0,
        max_iter: int = 1000,
        random_state: int = 42,
        baselines: dict[str, float] | None = None,
        feature_schema_version: int = 1,
    ) -> None:
        super().__init__(
            hyperparameters={
                "penalty": "l2",
                "C": float(C),
                "max_iter": int(max_iter),
                "solver": "lbfgs",
                "scaler": "StandardScaler",
                "random_state": int(random_state),
            },
            baselines=baselines,
            feature_schema_version=feature_schema_version,
        )
        self._C = float(C)
        self._max_iter = int(max_iter)
        self._random_state = int(random_state)

    def _build_estimator(self, X: NDArray[np.float64], y: NDArray[np.int8]) -> Any:
        # solver="lbfgs" детерминирован: повторное обучение даёт те же коэффициенты
        # при тех же данных (ТЗ 9.7 — воспроизводимость).
        # ТЗ 9.3 требует penalty="l2". В sklearn >= 1.8 сам параметр `penalty`
        # объявлен устаревшим, а L2 задаётся через l1_ratio=0 — эффект тот же.
        l2_via_l1_ratio = _sklearn_at_least(1, 8)
        kwargs: dict[str, Any] = {
            "C": self._C,
            "max_iter": self._max_iter,
            "solver": "lbfgs",
            "random_state": self._random_state,
        }
        if l2_via_l1_ratio:
            kwargs["l1_ratio"] = 0.0
        else:  # pragma: no cover - зависит от версии библиотеки
            kwargs["penalty"] = "l2"
        self._hyperparameters["l2_regularization"] = "l1_ratio=0" if l2_via_l1_ratio else "penalty=l2"
        model = LogisticRegression(**kwargs)
        return make_pipeline(StandardScaler(), model)

    def coefficients(self) -> dict[str, dict[str, float]]:
        """Коэффициенты в стандартизованном и исходном масштабе (для паспорта).

        ``standardized`` — то, что видит оптимизатор; ``raw`` — вклад на единицу
        признака в исходных единицах (для интерпретации на экране «Модель»).
        """
        pipeline = self.estimation_pipeline
        if not isinstance(pipeline, Pipeline):  # pragma: no cover - защита
            raise TypeError("ожидался sklearn Pipeline")
        scaler: StandardScaler = pipeline.named_steps["standardscaler"]
        classifier: LogisticRegression = pipeline.named_steps["logisticregression"]
        standardized = np.asarray(classifier.coef_[0], dtype=np.float64)
        scale = np.asarray(scaler.scale_, dtype=np.float64)
        raw = standardized / np.where(scale == 0.0, 1.0, scale)
        return {
            "standardized": dict(zip(FEATURES, (float(v) for v in standardized), strict=True)),
            "raw": dict(zip(FEATURES, (float(v) for v in raw), strict=True)),
            "intercept": {
                "raw": float(classifier.intercept_[0]),
                "center": float(-sum(standardized * np.asarray(scaler.mean_) / np.where(scale == 0.0, 1.0, scale))),
            },
        }

    def extra_card_fields(self) -> dict[str, Any]:
        return {"coefficients": self.coefficients()}
