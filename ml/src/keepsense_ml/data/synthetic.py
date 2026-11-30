"""Генератор синтетических данных (ТЗ 9.6).

Требования, которые здесь реализованы буквально:

1. Признаки сэмплируются независимо, с лёгкими корреляциями; ``satisfaction``
   коррелирует с ``workload_index`` на −0.3 (п. 1). Корреляции задаются на
   уровне рангов (Iman–Conover): маргинальные распределения остаются ровно
   теми, что в ТЗ, а совместная зависимость — заданной.
2. Истинная лог-оценка ``z`` — ровно по формуле п. 2, шум ``ε ~ Logistic(0, noise_sd)``.
3. ``b0`` подбирается бисекцией под долю положительных 15 % (п. 3).
4. ``noise_sd`` подбирается бисекцией так, чтобы ROC-AUC «оракула» (оценка ``z``
   без шума против шумных меток) был ≈ 0.70 (п. 4). Если при ``noise_sd = 0``
   потолок уже ниже 0.70 (так бывает при слабых коэффициентах), шум не
   добавляется, а фактический потолок честно пишется в паспорт.
5. Генератор детерминирован по ``seed``; датасет хешируется (п. 5).
6. Метка не участвует в генерации признаков (п. 6): ``X`` считается до того,
   как становятся известны ``y``, и не зависит от доли положительных.

Калибровка ``b0``/``noise_sd`` выполняется на «популяции» фиксированного зерна
и кешируется: это свойство механизма генерации, а не конкретной выборки,
поэтому разные ``seed`` дают разные выборки при одинаковом механизме меток.
"""

from __future__ import annotations

import hashlib
import json
from collections.abc import Sequence
from dataclasses import dataclass, field
from functools import lru_cache
from typing import TYPE_CHECKING, Final

import numpy as np
from numpy.typing import NDArray

from keepsense_ml.features import FEATURE_SCHEMA_VERSION, FEATURES

if TYPE_CHECKING:  # pragma: no cover - только для аннотаций
    import pandas as pd

__all__ = [
    "DEFAULT_N",
    "DEFAULT_SEED",
    "Dataset",
    "compute_data_hash",
    "generate",
    "sample_features",
    "true_logit",
]

DEFAULT_N: Final[int] = 5000
DEFAULT_SEED: Final[int] = 42

#: Целевая доля положительных (ТЗ 9.6 п. 3).
TARGET_POSITIVE_RATE: Final[float] = 0.15

#: Целевой потолок качества «оракула» (ТЗ 9.6 п. 4).
TARGET_ORACLE_AUC: Final[float] = 0.70

#: Размер калибровочной популяции и её зерно (не зависит от seed датасета).
_CALIBRATION_N: Final[int] = 20_000
_CALIBRATION_SEED: Final[int] = 20261130

#: Границы генерации из ТЗ 9.6 п. 1. Они уже контрактных диапазонов 5.1:
#: модель учится на 0.5–1.8 по окладу, а принимать должна 0.3–3.0.
_GENERATION_CLIPS: Final[dict[str, tuple[float, float]]] = {
    "salary_ratio": (0.5, 1.8),
    "workload_index": (0.1, 2.0),
    "kpi_score": (10.0, 100.0),
    "tenure_months": (1.0, 240.0),
    "satisfaction": (0.0, 1.0),
    "missed_1on1_ratio": (0.0, 1.0),
    "overtime_ratio": (0.0, 1.0),
}

#: Ранговые («лёгкие») корреляции между признаками, ТЗ 9.6 п. 1.
#: Ключ — пара признаков, значение — целевая корреляция Спирмена.
LATENT_CORRELATIONS: Final[dict[tuple[str, str], float]] = {
    ("workload_index", "satisfaction"): -0.30,
    ("tenure_months", "salary_ratio"): 0.12,
    ("tenure_months", "kpi_score"): 0.15,
    ("satisfaction", "kpi_score"): 0.10,
    ("workload_index", "kpi_score"): -0.10,
}


@dataclass(frozen=True, slots=True)
class Dataset:
    """Сгенерированный или загруженный датасет с метаданными воспроизводимости."""

    X: NDArray[np.float64]
    y: NDArray[np.int8]
    feature_names: tuple[str, ...] = FEATURES
    seed: int = DEFAULT_SEED
    n: int = DEFAULT_N
    b0: float = 0.0
    noise_sd: float = 0.0
    positive_rate: float = 0.0
    data_hash: str = ""
    bayes_ceiling_roc_auc: float = 0.0
    correlations: dict[str, dict[str, float]] = field(default_factory=dict)

    @property
    def n_positive(self) -> int:
        return int(self.y.sum())

    def frame(self) -> pd.DataFrame:
        """Датафрейм ``X + y`` для отчётов и ручного анализа."""
        import pandas as pd

        frame = pd.DataFrame(self.X, columns=list(self.feature_names))
        frame["y"] = self.y.astype(int)
        return frame

    def as_metadata(self) -> dict[str, object]:
        """Метаданные для паспорта модели (без самих данных — ТЗ ML-5)."""
        return {
            "seed": self.seed,
            "n": self.n,
            "positive_rate": self.positive_rate,
            "data_hash": self.data_hash,
            "bayes_ceiling_roc_auc": self.bayes_ceiling_roc_auc,
            "b0": self.b0,
            "noise_sd": self.noise_sd,
        }


def _sigmoid(z: NDArray[np.float64] | float) -> NDArray[np.float64]:
    """Численно устойчивая логистическая функция."""
    values = np.asarray(z, dtype=np.float64)
    out = np.empty_like(values)
    positive = values >= 0
    out[positive] = 1.0 / (1.0 + np.exp(-values[positive]))
    exp_z = np.exp(values[~positive])
    out[~positive] = exp_z / (1.0 + exp_z)
    return out


def _auc(labels: NDArray[np.int8], scores: NDArray[np.float64]) -> float:
    """ROC-AUC по Манну–Уитни (без scipy/sklearn: модуль данных независим от ML)."""
    positives = int(labels.sum())
    negatives = int(labels.size - positives)
    if positives == 0 or negatives == 0:
        raise ValueError("ROC-AUC не определён: в выборке только один класс")
    order = np.argsort(scores, kind="mergesort")
    ranks = np.empty(scores.size, dtype=np.float64)
    ranks[order] = np.arange(1, scores.size + 1, dtype=np.float64)
    numerator = ranks[labels == 1].sum() - positives * (positives + 1) / 2.0
    return float(numerator / (positives * negatives))


def _correlation_matrix() -> NDArray[np.float64]:
    """Корреляционная матрица латентных нормальных величин (7×7)."""
    size = len(FEATURES)
    matrix = np.eye(size, dtype=np.float64)
    index = {name: i for i, name in enumerate(FEATURES)}
    for (left, right), rho in LATENT_CORRELATIONS.items():
        matrix[index[left], index[right]] = rho
        matrix[index[right], index[left]] = rho
    # Проверка положительной определённости: иначе Холецкий упадёт невнятно.
    np.linalg.cholesky(matrix)
    return matrix


def _rank_match(values: NDArray[np.float64], latent: NDArray[np.float64]) -> NDArray[np.float64]:
    """Переставляет значения так, чтобы их ранги совпали с рангами ``latent``.

    Маргинальное распределение при этом не меняется (перестановка), а ранговая
    корреляция с латентной величиной становится ровно заданной.
    """
    order = np.argsort(np.argsort(latent, kind="stable"), kind="stable")
    return np.sort(values, kind="stable")[order]


def _sample_features(rng: np.random.Generator, n: int) -> NDArray[np.float64]:
    """Сэмплирует 7 признаков (ТЗ 9.6 п. 1) — без метки, без знания о доле классов."""
    latent = rng.multivariate_normal(
        mean=np.zeros(len(FEATURES), dtype=np.float64),
        cov=_correlation_matrix(),
        size=n,
        method="cholesky",
    )
    marginals: dict[str, NDArray[np.float64]] = {
        "salary_ratio": rng.normal(1.0, 0.2, n),
        "workload_index": rng.normal(0.85, 0.3, n),
        "kpi_score": rng.normal(62.0, 14.0, n),
        "tenure_months": rng.gamma(shape=2.0, scale=14.0, size=n),
        "satisfaction": rng.beta(5.0, 4.0, size=n),
        "missed_1on1_ratio": rng.beta(1.2, 6.0, size=n),
        "overtime_ratio": rng.beta(1.3, 9.0, size=n),
    }
    columns: dict[str, NDArray[np.float64]] = {
        name: _rank_match(marginals[name], latent[:, i]) for i, name in enumerate(FEATURES)
    }
    # П. 1: переработки = Beta(1.3, 9) + 0.15 × max(0, workload − 1).
    workload = columns["workload_index"]
    columns["overtime_ratio"] = columns["overtime_ratio"] + 0.15 * np.maximum(0.0, workload - 1.0)
    # П. 1: стаж округляется до полных месяцев.
    columns["tenure_months"] = np.round(columns["tenure_months"])

    X = np.empty((n, len(FEATURES)), dtype=np.float64)
    for i, name in enumerate(FEATURES):
        low, high = _GENERATION_CLIPS[name]
        X[:, i] = np.clip(columns[name], low, high)
    return X


def sample_features(n: int, seed: int) -> NDArray[np.float64]:
    """Признаки без метки — детерминированно по ``seed``.

    Отдельная точка входа нужна тестам отсутствия утечки: ``X`` получается
    из того же зерна и без участия ``y``.
    """
    if n < 1:
        raise ValueError("n должно быть >= 1")
    feature_sequence = np.random.SeedSequence(seed).spawn(3)[0]
    return _sample_features(np.random.default_rng(feature_sequence), n)


def true_logit(X: NDArray[np.float64]) -> NDArray[np.float64]:
    """Истинная лог-оценка ``z`` без ``b0`` (ТЗ 9.6 п. 2)."""
    matrix = np.atleast_2d(np.asarray(X, dtype=np.float64))
    if matrix.shape[1] != len(FEATURES):
        raise ValueError(
            f"ожидался вектор из {len(FEATURES)} признаков, получено {matrix.shape[1]}"
        )
    col = {name: matrix[:, i] for i, name in enumerate(FEATURES)}
    tenure = col["tenure_months"]
    z = (
        -1.2 * (col["salary_ratio"] - 1.0)
        + 1.1 * (col["workload_index"] - 0.8)
        - 0.4 * (col["kpi_score"] - 62.0) / 14.0
        + 0.8 * (tenure < 12).astype(np.float64)
        - 0.2 * np.minimum(tenure, 60.0) / 60.0
        - 1.8 * (col["satisfaction"] - 0.55)
        + 1.5 * col["missed_1on1_ratio"]
        + 1.3 * col["overtime_ratio"]
    )
    return np.asarray(z, dtype=np.float64)


@dataclass(frozen=True, slots=True)
class _Calibration:
    """Результат калибровки механизма меток на популяции."""

    b0: float
    noise_sd: float
    bayes_ceiling_roc_auc: float


def _bisect_b0(
    z: NDArray[np.float64],
    unit_noise: NDArray[np.float64],
    noise_sd: float,
    target_rate: float,
) -> float:
    """Бисекция ``b0`` под заданную долю положительных (ТЗ 9.6 п. 3)."""
    low, high = -25.0, 25.0
    for _ in range(48):
        middle = 0.5 * (low + high)
        mean_probability = float(
            _sigmoid(z + middle + noise_sd * unit_noise).mean()
        )
        if mean_probability < target_rate:
            low = middle
        else:
            high = middle
    return 0.5 * (low + high)


def _ceiling_auc(
    z: NDArray[np.float64],
    unit_noise: NDArray[np.float64],
    label_uniform: NDArray[np.float64],
    noise_sd: float,
    b0: float,
) -> float:
    """ROC-AUC «оракула»: оценка ``z`` (без шума) против шумных меток (ТЗ 9.6 п. 4)."""
    probabilities = _sigmoid(z + b0 + noise_sd * unit_noise)
    labels = (label_uniform < probabilities).astype(np.int8)
    if np.min(labels) == np.max(labels):  # pragma: no cover - вырожденный случай
        return 0.5
    return _auc(labels, z)


@lru_cache(maxsize=8)
def _calibrate(
    target_rate: float = TARGET_POSITIVE_RATE,
    target_auc: float = TARGET_ORACLE_AUC,
) -> _Calibration:
    """Подбирает ``b0`` и ``noise_sd`` на фиксированной популяции (кешируется).

    Сначала проверяется ``noise_sd = 0``: если потолок уже не выше целевого,
    добавлять шум бессмысленно (он только ухудшит качество). Иначе — бисекция
    по ``noise_sd``: при росте шума AUC монотонно падает.
    """
    rng = np.random.default_rng(np.random.SeedSequence(_CALIBRATION_SEED))
    z = true_logit(_sample_features(rng, _CALIBRATION_N))
    unit_noise = rng.logistic(0.0, 1.0, size=z.size)
    label_uniform = rng.random(z.size)

    b0_zero = _bisect_b0(z, unit_noise, 0.0, target_rate)
    auc_zero = _ceiling_auc(z, unit_noise, label_uniform, 0.0, b0_zero)
    if auc_zero <= target_auc:
        return _Calibration(b0=b0_zero, noise_sd=0.0, bayes_ceiling_roc_auc=auc_zero)

    low, high = 0.0, 1.0
    while True:
        high_auc = _ceiling_auc(
            z, unit_noise, label_uniform, high, _bisect_b0(z, unit_noise, high, target_rate)
        )
        if high_auc <= target_auc or high > 64.0:
            break
        low, high = high, high * 2.0
    for _ in range(32):
        middle = 0.5 * (low + high)
        b0 = _bisect_b0(z, unit_noise, middle, target_rate)
        if _ceiling_auc(z, unit_noise, label_uniform, middle, b0) > target_auc:
            low = middle
        else:
            high = middle
    noise_sd = 0.5 * (low + high)
    b0 = _bisect_b0(z, unit_noise, noise_sd, target_rate)
    return _Calibration(
        b0=b0,
        noise_sd=noise_sd,
        bayes_ceiling_roc_auc=_ceiling_auc(z, unit_noise, label_uniform, noise_sd, b0),
    )


def compute_data_hash(
    X: NDArray[np.float64],
    y: NDArray[np.int8],
    *,
    seed: int | None = None,
    n: int | None = None,
) -> str:
    """SHA-256 датасета: схема, порядок признаков, значения и метки (ТЗ 9.6 п. 5)."""
    header = {
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "features": list(FEATURES),
        "n": int(n if n is not None else X.shape[0]),
        "seed": seed,
        "dtype": "float64-le",
    }
    digest = hashlib.sha256(json.dumps(header, sort_keys=True, ensure_ascii=False).encode("utf-8"))
    digest.update(np.ascontiguousarray(X, dtype="<f8").tobytes())
    digest.update(np.ascontiguousarray(y, dtype=np.int8).tobytes())
    return digest.hexdigest()


def _correlations(X: NDArray[np.float64]) -> dict[str, dict[str, float]]:
    """Пирсон/Спирмен для пары «нагрузка × удовлетворённость» (ТЗ 9.6 п. 1)."""
    workload = X[:, FEATURES.index("workload_index")]
    satisfaction = X[:, FEATURES.index("satisfaction")]
    pearson = float(np.corrcoef(workload, satisfaction)[0, 1])
    ranks = np.argsort(np.argsort(workload)), np.argsort(np.argsort(satisfaction))
    spearman = float(np.corrcoef(ranks[0], ranks[1])[0, 1])
    return {
        "pearson": {"workload_index~satisfaction": pearson},
        "spearman": {"workload_index~satisfaction": spearman},
    }


def generate(
    n: int = DEFAULT_N,
    seed: int = DEFAULT_SEED,
    noise_sd: float | None = None,
) -> Dataset:
    """Генерирует датасет ``(X, y)`` строго по ТЗ 9.6.

    :param n: число строк (по умолчанию 5000).
    :param seed: зерно генератора (детерминизм и ``data_hash``).
    :param noise_sd: если задано, шум метки фиксируется (масштаб логистического
        распределения), ``b0`` подбирается под долю 15 %; иначе ``noise_sd``
        подбирается под потолок ROC-AUC ≈ 0.70.
    """
    if n < 1:
        raise ValueError("n должно быть >= 1")
    if noise_sd is not None and noise_sd < 0:
        raise ValueError("noise_sd не может быть отрицательным")

    feature_sequence, label_sequence = np.random.SeedSequence(seed).spawn(3)[:2]
    X = _sample_features(np.random.default_rng(feature_sequence), n)

    calibration = _calibrate()
    noise = calibration.noise_sd if noise_sd is None else float(noise_sd)
    if noise_sd is None:
        b0 = calibration.b0
        ceiling = calibration.bayes_ceiling_roc_auc
    else:
        # Явно заданный шум: b0 всё равно подбирается под долю 15 % (ТЗ 9.6 п. 3),
        # а фактический потолок качества честно измеряется на популяции.
        population_rng = np.random.default_rng(np.random.SeedSequence(_CALIBRATION_SEED))
        z_population = true_logit(_sample_features(population_rng, _CALIBRATION_N))
        unit_noise = population_rng.logistic(0.0, 1.0, size=z_population.size)
        label_uniform = population_rng.random(z_population.size)
        b0 = _bisect_b0(z_population, unit_noise, noise, TARGET_POSITIVE_RATE)
        ceiling = _ceiling_auc(z_population, unit_noise, label_uniform, noise, b0)

    rng_labels = np.random.default_rng(label_sequence)
    z = true_logit(X)
    epsilon = (
        rng_labels.logistic(0.0, noise, size=n) if noise > 0 else np.zeros(n, dtype=np.float64)
    )
    probabilities = _sigmoid(z + b0 + epsilon)
    y = (rng_labels.random(n) < probabilities).astype(np.int8)

    return Dataset(
        X=X,
        y=y,
        seed=seed,
        n=n,
        b0=float(b0),
        noise_sd=float(noise),
        positive_rate=float(y.mean()),
        data_hash=compute_data_hash(X, y, seed=seed, n=n),
        bayes_ceiling_roc_auc=float(ceiling),
        correlations=_correlations(X),
    )


def dataset_from_arrays(
    X: Sequence[Sequence[float]] | NDArray[np.float64],
    y: Sequence[int] | NDArray[np.int8],
    *,
    seed: int | None = None,
    data_hash: str | None = None,
) -> Dataset:
    """Собирает :class:`Dataset` из готовых массивов (CSV-источник, ТЗ 9.10)."""
    matrix = np.asarray(X, dtype=np.float64)
    labels = np.asarray(y, dtype=np.int8)
    if matrix.ndim != 2 or matrix.shape[1] != len(FEATURES):
        raise ValueError(f"ожидалась матрица N×{len(FEATURES)}, получено {matrix.shape}")
    if labels.shape[0] != matrix.shape[0]:
        raise ValueError("число строк X и y не совпадает")
    return Dataset(
        X=matrix,
        y=labels,
        seed=seed if seed is not None else DEFAULT_SEED,
        n=int(matrix.shape[0]),
        positive_rate=float(labels.mean()) if labels.size else 0.0,
        data_hash=data_hash or compute_data_hash(matrix, labels, seed=seed),
        correlations=_correlations(matrix),
    )
