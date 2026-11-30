"""Производительность батча 200 записей с объяснениями (ML-4)."""

from __future__ import annotations

import time

import numpy as np
import pytest

from keepsense_ml.explain import explain_batch
from keepsense_ml.features import FEATURE_RANGES, FEATURES
from keepsense_ml.models import ModelArtifact

BATCH_SIZE = 200


def _random_batch(seed: int = 2026) -> np.ndarray:
    rng = np.random.default_rng(seed)
    return np.column_stack(
        [
            rng.uniform(*FEATURE_RANGES[name], size=BATCH_SIZE)
            for name in FEATURES
        ]
    )


@pytest.mark.parametrize(
    ("algorithm", "budget_seconds"),
    [
        ("LOGREG", 0.3),
        ("RULES", 0.3),
        ("RANDOM_FOREST", 1.0),
        ("GRADIENT_BOOSTING", 1.0),
    ],
)
def test_batch_200_with_seven_occlusions(
    artifacts: dict[str, ModelArtifact], algorithm: str, budget_seconds: float
) -> None:
    """Батч 200 записей + 7 occlusion-проходов укладывается в бюджет ML-4."""
    artifact = artifacts[algorithm]
    batch = _random_batch()
    # Прогрев: первый вызов включает ленивую инициализацию BLAS/деревьев.
    artifact.model.predict_proba(batch)
    explain_batch(artifact.model, batch, artifact.baselines)

    started = time.perf_counter()
    probabilities = artifact.model.predict_proba(batch)
    explanations = explain_batch(artifact.model, batch, artifact.baselines)
    elapsed = time.perf_counter() - started

    assert probabilities.shape == (BATCH_SIZE,)
    assert len(explanations) == BATCH_SIZE
    assert all(len(factors) == len(FEATURES) for factors in explanations)
    assert elapsed < budget_seconds, (
        f"{algorithm}: {elapsed:.3f} c > {budget_seconds} c (ML-4)"
    )
