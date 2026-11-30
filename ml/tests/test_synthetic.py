"""Синтетические данные: детерминизм, отсутствие утечки, потолок качества (ТЗ 9.6)."""

from __future__ import annotations

import numpy as np
import pytest

from keepsense_ml.data.synthetic import (
    DEFAULT_SEED,
    compute_data_hash,
    generate,
    sample_features,
    true_logit,
)
from keepsense_ml.features import FEATURE_RANGES, FEATURES


def _pearson(left: np.ndarray, right: np.ndarray) -> float:
    return float(np.corrcoef(left, right)[0, 1])


def _ks_statistic(left: np.ndarray, right: np.ndarray) -> float:
    """Статистика Колмогорова–Смирнова для двух выборок (без scipy)."""
    grid = np.sort(np.concatenate([left, right]))
    cdf_left = np.searchsorted(np.sort(left), grid, side="right") / left.size
    cdf_right = np.searchsorted(np.sort(right), grid, side="right") / right.size
    return float(np.max(np.abs(cdf_left - cdf_right)))


def _auc(labels: np.ndarray, scores: np.ndarray) -> float:
    positives = int(labels.sum())
    negatives = int(labels.size - positives)
    order = np.argsort(scores, kind="mergesort")
    ranks = np.empty(scores.size)
    ranks[order] = np.arange(1, scores.size + 1)
    numerator = ranks[labels == 1].sum() - positives * (positives + 1) / 2
    return float(numerator / (positives * negatives))


# --- детерминизм -----------------------------------------------------------
def test_same_seed_gives_same_dataset() -> None:
    first = generate(400, DEFAULT_SEED)
    second = generate(400, DEFAULT_SEED)
    assert first.data_hash == second.data_hash
    np.testing.assert_array_equal(first.X, second.X)
    np.testing.assert_array_equal(first.y, second.y)


def test_different_seed_gives_different_dataset() -> None:
    first = generate(400, 1)
    second = generate(400, 2)
    assert first.data_hash != second.data_hash
    assert not np.array_equal(first.X, second.X)


def test_hash_covers_features_and_labels() -> None:
    dataset = generate(300, 5)
    flipped = dataset.y.copy()
    flipped[0] = 1 - flipped[0]
    assert compute_data_hash(dataset.X, flipped, seed=5, n=300) != dataset.data_hash
    moved = dataset.X.copy()
    moved[0, 0] += 0.01
    assert compute_data_hash(moved, dataset.y, seed=5, n=300) != dataset.data_hash


# --- свойства выборки ------------------------------------------------------
def test_shapes_ranges_and_types() -> None:
    dataset = generate(500, 3)
    assert dataset.X.shape == (500, len(FEATURES))
    assert dataset.y.shape == (500,)
    assert set(np.unique(dataset.y)) <= {0, 1}
    for index, name in enumerate(FEATURES):
        low, high = FEATURE_RANGES[name]
        column = dataset.X[:, index]
        assert column.min() >= low
        assert column.max() <= high
        assert np.isfinite(column).all()


def test_tenure_is_whole_months() -> None:
    dataset = generate(300, 11)
    tenure = dataset.X[:, FEATURES.index("tenure_months")]
    np.testing.assert_array_equal(tenure, np.round(tenure))


def test_positive_rate_and_ceiling_close_to_targets() -> None:
    dataset = generate(5000, DEFAULT_SEED)
    assert abs(dataset.positive_rate - 0.15) < 0.02
    assert abs(dataset.bayes_ceiling_roc_auc - 0.70) < 0.02
    assert dataset.noise_sd > 0.0
    assert dataset.b0 < 0.0


def test_explicit_noise_keeps_fifteen_percent() -> None:
    dataset = generate(5000, DEFAULT_SEED, noise_sd=0.0)
    assert abs(dataset.positive_rate - 0.15) < 0.02
    # Без шума потолок выше целевого: это и есть смысл подбора noise_sd.
    assert dataset.bayes_ceiling_roc_auc > 0.70


def test_satisfaction_workload_correlation() -> None:
    dataset = generate(5000, DEFAULT_SEED)
    workload = dataset.X[:, FEATURES.index("workload_index")]
    satisfaction = dataset.X[:, FEATURES.index("satisfaction")]
    pearson = _pearson(workload, satisfaction)
    assert abs(pearson - (-0.3)) < 0.06
    spearman = _pearson(
        np.argsort(np.argsort(workload)), np.argsort(np.argsort(satisfaction))
    )
    assert abs(spearman - (-0.3)) < 0.06


# --- отсутствие утечки -----------------------------------------------------
def test_features_are_generated_without_labels() -> None:
    """X считается отдельной функцией от seed и не зависит от меточного механизма.

    Если признаки генерировались бы с участием ``y``, то смена ``noise_sd``
    (влияет только на метки) или регенерация X без меток не дала бы совпадения.
    """
    dataset = generate(600, 42)
    np.testing.assert_array_equal(sample_features(600, 42), dataset.X)

    noisier = generate(600, 42, noise_sd=1.75)
    np.testing.assert_array_equal(noisier.X, dataset.X)
    assert not np.array_equal(noisier.y, dataset.y)


def test_no_single_feature_leaks_the_label() -> None:
    """Ни один признак не предсказывает метку слишком хорошо (признак утечки).

    Признаки обязаны коррелировать с меткой лишь настолько, насколько это задано
    логитом 9.6: одиночный признак не должен давать AUC, близкий к 1.
    """
    dataset = generate(5000, DEFAULT_SEED)
    for index, name in enumerate(FEATURES):
        column = dataset.X[:, index]
        correlation = _pearson(column, dataset.y)
        assert abs(correlation) < 0.25, f"{name}: |r|={abs(correlation):.3f}"
        auc = _auc(dataset.y, column)
        assert 0.35 < auc < 0.65, f"{name}: AUC={auc:.3f}"
        ks = _ks_statistic(column[dataset.y == 0], column[dataset.y == 1])
        assert ks < 0.25, f"{name}: KS={ks:.3f}"


def test_label_is_not_a_deterministic_function_of_features() -> None:
    """В данных есть шум метки: иначе модель выучила бы правило наизусть."""
    dataset = generate(2000, DEFAULT_SEED)
    logit = true_logit(dataset.X)
    # Потолок «оракула» заметно ниже 1.0 — метка стохастическая.
    assert dataset.bayes_ceiling_roc_auc < 0.85
    assert np.corrcoef(logit, dataset.y)[0, 1] < 0.5


@pytest.mark.parametrize("bad_value", [0, -1])
def test_generate_rejects_bad_size(bad_value: int) -> None:
    with pytest.raises(ValueError):
        generate(bad_value, 1)


def test_generate_rejects_negative_noise() -> None:
    with pytest.raises(ValueError):
        generate(100, 1, noise_sd=-0.1)
