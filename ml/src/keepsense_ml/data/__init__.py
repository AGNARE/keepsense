"""Генерация данных для обучения (ТЗ 9.6) и загрузка CSV (ТЗ 9.10, задел).

Модуль намеренно не импортирует scikit-learn: генератор — часть данных, а не
модели, и должен быть проверяем независимо (в том числе на отсутствие утечки).
"""

from keepsense_ml.data.synthetic import (
    DEFAULT_N,
    DEFAULT_SEED,
    Dataset,
    generate,
    sample_features,
    true_logit,
)

__all__ = ["DEFAULT_N", "DEFAULT_SEED", "Dataset", "generate", "sample_features", "true_logit"]
