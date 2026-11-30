"""Контракт признаков модели (ТЗ 5.1, ``feature_schema_version = 1``).

Порядок признаков фиксирован и совпадает с порядком в Java-бэкенде и в
``docs/ml-contract/test-vectors.json``. Допустимые диапазоны — из таблицы 5.1.

Признаки вычисляет бэкенд; ML-сервис их не пересчитывает и не восстанавливает:
он только валидирует и передаёт в модель. Поэтому любое расхождение диапазонов
между Java и Python ловится контрактными тестами, а не «на глаз».
"""

from __future__ import annotations

import math
from collections.abc import Mapping, Sequence
from dataclasses import dataclass

import numpy as np
from numpy.typing import NDArray

__all__ = [
    "FEATURES",
    "FEATURE_DEFAULTS",
    "FEATURE_LABELS_RU",
    "FEATURE_RANGES",
    "FEATURE_SCHEMA_VERSION",
    "FeatureError",
    "to_vector",
    "validate_features",
    "validate_vector",
]

#: Порядок фиксирован (ТЗ 5.1). Менять нельзя: это контракт с Java и тест-векторами.
FEATURES: tuple[str, ...] = (
    "salary_ratio",
    "workload_index",
    "kpi_score",
    "tenure_months",
    "satisfaction",
    "missed_1on1_ratio",
    "overtime_ratio",
)

FEATURE_SCHEMA_VERSION = 1

#: Допустимые диапазоны из ТЗ 5.1 (включительно с обеих сторон).
FEATURE_RANGES: dict[str, tuple[float, float]] = {
    "salary_ratio": (0.3, 3.0),
    "workload_index": (0.0, 2.0),
    "kpi_score": (0.0, 100.0),
    "tenure_months": (0.0, 600.0),
    "satisfaction": (0.0, 1.0),
    "missed_1on1_ratio": (0.0, 1.0),
    "overtime_ratio": (0.0, 1.0),
}

#: Значения по умолчанию при отсутствии данных (ТЗ 5.1, последний столбец).
#: Для ``tenure_months`` ТЗ говорит «не бывает пустым», поэтому 0 — нейтральное.
FEATURE_DEFAULTS: dict[str, float] = {
    "salary_ratio": 1.0,
    "workload_index": 0.7,
    "kpi_score": 60.0,
    "tenure_months": 0.0,
    "satisfaction": 0.5,
    "missed_1on1_ratio": 0.0,
    "overtime_ratio": 0.0,
}

#: Человекочитаемые названия для отчётов (в API отдаются только коды — ТЗ 9.5).
FEATURE_LABELS_RU: dict[str, str] = {
    "salary_ratio": "Оклад к среднему по грейду",
    "workload_index": "Индекс нагрузки",
    "kpi_score": "KPI за месяц",
    "tenure_months": "Стаж, месяцев",
    "satisfaction": "Удовлетворённость (пульс, 90 дней)",
    "missed_1on1_ratio": "Пропущенные 1:1",
    "overtime_ratio": "Доля переработок",
}


@dataclass(frozen=True, slots=True)
class FeatureError:
    """Одна ошибка валидации признака (для 422 с перечислением полей)."""

    field: str
    code: str
    message: str

    def as_dict(self) -> dict[str, str]:
        return {"field": self.field, "code": self.code, "message": self.message}


def _is_number(value: object) -> bool:
    """True для конечных int/float (bool — не число: JSON ``true`` не признак)."""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return False
    return math.isfinite(float(value))


def validate_features(
    features: Mapping[str, object],
    *,
    field_prefix: str = "features",
) -> list[FeatureError]:
    """Проверяет 7 признаков: наличие, тип, конечность, диапазон.

    Возвращает список ошибок (пустой — всё корректно). Неизвестные ключи
    игнорируются: контракт описывает ровно 7 признаков, а лишние поля —
    забота вызывающей стороны (смена схемы сопровождается ростом версии).
    """
    errors: list[FeatureError] = []
    for name in FEATURES:
        field_name = f"{field_prefix}.{name}"
        if name not in features:
            errors.append(FeatureError(field_name, "MISSING", "признак обязателен"))
            continue
        value = features[name]
        if not _is_number(value):
            errors.append(FeatureError(field_name, "NOT_A_NUMBER", "значение должно быть числом"))
            continue
        low, high = FEATURE_RANGES[name]
        numeric = float(value)  # type: ignore[arg-type]  # проверено _is_number
        if numeric < low or numeric > high:
            errors.append(
                FeatureError(
                    field_name,
                    "OUT_OF_RANGE",
                    f"значение {numeric:g} вне диапазона [{low:g}, {high:g}]",
                )
            )
    return errors


def validate_vector(values: Sequence[float]) -> list[FeatureError]:
    """Проверяет вектор в порядке :data:`FEATURES` (используется в тестах и CLI)."""
    errors: list[FeatureError] = []
    if len(values) != len(FEATURES):
        return [FeatureError("vector", "BAD_LENGTH", f"ожидалось {len(FEATURES)} значений")]
    for name, value in zip(FEATURES, values, strict=True):
        low, high = FEATURE_RANGES[name]
        if not _is_number(value):
            errors.append(FeatureError(name, "NOT_A_NUMBER", "значение должно быть числом"))
        elif float(value) < low or float(value) > high:
            errors.append(
                FeatureError(
                    name,
                    "OUT_OF_RANGE",
                    f"значение {float(value):g} вне [{low:g}, {high:g}]",
                )
            )
    return errors


def to_vector(features: Mapping[str, object]) -> NDArray[np.float64]:
    """Преобразует словарь признаков в вектор фиксированного порядка.

    Предполагает, что :func:`validate_features` уже не вернула ошибок.
    """
    try:
        return np.asarray([float(features[name]) for name in FEATURES], dtype=np.float64)  # type: ignore[arg-type]
    except (KeyError, TypeError, ValueError) as exc:  # pragma: no cover - защита от misuse
        raise ValueError(f"Некорректный набор признаков: {exc}") from exc
