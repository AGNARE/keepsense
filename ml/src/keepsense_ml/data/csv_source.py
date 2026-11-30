"""Источник ``csv:<path>`` — путь к реальным данным (ТЗ 9.10, задел).

MVP обучается на синтетике, но контракт «источник данных» заложен сразу:
паспорт получает ``data_origin = REAL``, а метрики считаются тем же кодом, что
и для синтетики. Условия запуска дообучения (≥ 100 уходов, ≥ 1000 пар) —
ответственность эксплуатации, здесь они не проверяются.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np
import pandas as pd

from keepsense_ml.data.synthetic import Dataset, compute_data_hash, dataset_from_arrays
from keepsense_ml.features import FEATURE_RANGES, FEATURES

__all__ = ["LABEL_COLUMNS", "load_csv_dataset"]

#: Допустимые имена колонки с меткой (факт ухода).
LABEL_COLUMNS: tuple[str, ...] = ("y", "label", "target", "left", "left_company")


def load_csv_dataset(path: Path) -> Dataset:
    """Читает CSV с 7 признаками и колонкой метки.

    :raises FileNotFoundError: файла нет.
    :raises ValueError: не хватает колонок или значения выходят за диапазоны 5.1.
    """
    frame = pd.read_csv(path)
    missing = [name for name in FEATURES if name not in frame.columns]
    if missing:
        raise ValueError(f"в CSV нет колонок признаков: {', '.join(missing)}")
    label_column = next((name for name in LABEL_COLUMNS if name in frame.columns), None)
    if label_column is None:
        raise ValueError(
            f"в CSV нет колонки метки; ожидалась одна из: {', '.join(LABEL_COLUMNS)}"
        )
    features = frame.loc[:, list(FEATURES)].to_numpy(dtype=np.float64)
    if not np.isfinite(features).all():
        raise ValueError("в CSV есть пропуски или нечисловые значения в признаках")
    for index, name in enumerate(FEATURES):
        low, high = FEATURE_RANGES[name]
        column = features[:, index]
        if column.min() < low or column.max() > high:
            raise ValueError(
                f"признак {name} вне диапазона [{low:g}, {high:g}]: "
                f"минимум {column.min():g}, максимум {column.max():g}"
            )
    labels = frame[label_column].astype(int).to_numpy(dtype=np.int8)
    if labels.min() < 0 or labels.max() > 1:
        raise ValueError("метка должна принимать значения 0/1")
    data_hash = compute_data_hash(features, labels, seed=None)
    return dataset_from_arrays(features, labels, data_hash=data_hash)
