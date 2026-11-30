"""Алгоритмы риска (ТЗ 9.3) и фабрика по коду алгоритма."""

from __future__ import annotations

from typing import Any

from keepsense_ml.models.base import ALGORITHMS, BaseRiskModel, ModelMetadata, RiskModel
from keepsense_ml.models.boosting import GradientBoostingModel
from keepsense_ml.models.forest import RandomForestModel
from keepsense_ml.models.logreg import LogRegModel
from keepsense_ml.models.registry import ModelArtifact, ModelNotAvailable, Registry
from keepsense_ml.models.rules import RULES_PARAMETERS, RULES_WEIGHTS, RulesModel

__all__ = [
    "ALGORITHMS",
    "MODEL_CLASSES",
    "BaseRiskModel",
    "GradientBoostingModel",
    "LogRegModel",
    "ModelArtifact",
    "ModelMetadata",
    "ModelNotAvailable",
    "RULES_PARAMETERS",
    "RULES_WEIGHTS",
    "RandomForestModel",
    "Registry",
    "RiskModel",
    "RulesModel",
    "create_model",
]

#: Фабрика: код алгоритма → класс модели.
MODEL_CLASSES: dict[str, type[BaseRiskModel]] = {
    LogRegModel.algorithm: LogRegModel,
    RandomForestModel.algorithm: RandomForestModel,
    GradientBoostingModel.algorithm: GradientBoostingModel,
    RulesModel.algorithm: RulesModel,
}


def create_model(algorithm: str, **kwargs: Any) -> BaseRiskModel:
    """Создаёт необученную модель по коду алгоритма (регистр не важен)."""
    code = algorithm.strip().upper()
    try:
        model_class = MODEL_CLASSES[code]
    except KeyError as exc:
        raise ValueError(f"неизвестный алгоритм: {algorithm!r}") from exc
    return model_class(**kwargs)
