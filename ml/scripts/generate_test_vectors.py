"""Генератор общих тест-векторов ``RULES`` для Python и Java (ТЗ 9.8, NFR-ML-INT-2).

Файл ``docs/ml-contract/test-vectors.json`` — единственный источник чисел для
Java-fallback бэкенда. Он собирается детерминированно (без дат и случайностей
вне фиксированного зерна), поэтому его можно проверять в CI::

    uv run python scripts/generate_test_vectors.py --check

Состав векторов: пример из ТЗ, все минимумы и максимумы диапазонов, «нулевой»
вектор (все компоненты правил равны 0), границы каждого признака по отдельности,
края зажимов и детерминированная псевдослучайная выборка.

`expected_contributions` считаются ровно по ТЗ 9.5: замещение признака
медианой обучающей выборки (``baselines``) и умножение разницы вероятностей на
100. Базовые значения записаны в файл, чтобы Java-реализация не угадывала их.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

import numpy as np
from sklearn.model_selection import train_test_split

from keepsense_ml.data.synthetic import DEFAULT_N, DEFAULT_SEED, generate
from keepsense_ml.explain import explain_one
from keepsense_ml.features import FEATURE_RANGES, FEATURE_SCHEMA_VERSION, FEATURES
from keepsense_ml.models.rules import (
    COMPONENT_BY_FEATURE,
    RULES_PARAMETERS,
    RULES_WEIGHTS,
    RulesModel,
    rules_probability_one,
)

#: Куда пишется файл: ``<repo>/docs/ml-contract/test-vectors.json``.
OUTPUT_PATH = Path(__file__).resolve().parents[2] / "docs" / "ml-contract" / "test-vectors.json"

#: Допуск сравнения, который обязаны соблюдать обе стороны (ТЗ 9.8: 1e-6;
#: Python-тест проверяет строже — 1e-9, как требуют тест-векторы).
TOLERANCE = 1e-6

#: Число знаков после запятой в файле.
DIGITS = 9

#: Тип описания вектора: идентификатор, значения в порядке FEATURES, пояснение.
VectorSpec = tuple[str, tuple[float, ...], str]

#: Явные векторы: (id, значения в порядке FEATURES, короткое пояснение).
_EXPLICIT_VECTORS: tuple[VectorSpec, ...] = (
    ("v01-tz-example", (0.8, 1.3, 45.0, 9.0, 0.4, 0.5, 0.2), "пример из ТЗ 9.4"),
    ("v02-all-min", (0.3, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), "минимумы 5.1"),
    ("v03-all-max", (3.0, 2.0, 100.0, 600.0, 1.0, 1.0, 1.0), "максимумы 5.1"),
    ("v04-defaults", (1.0, 0.7, 60.0, 24.0, 0.5, 0.0, 0.0), "умолчания 5.1"),
    ("v05-zero-components", (1.0, 0.6, 70.0, 18.0, 0.6, 0.0, 0.0), "все компоненты = 0"),
    ("v06-min-salary", (0.3, 0.84, 62.0, 24.0, 0.56, 0.15, 0.11), "мин. оклад"),
    ("v07-max-salary", (3.0, 0.84, 62.0, 24.0, 0.56, 0.15, 0.11), "макс. оклад"),
    ("v08-min-workload", (1.0, 0.0, 62.0, 24.0, 0.56, 0.15, 0.11), "нагрузка 0"),
    ("v09-max-workload", (1.0, 2.0, 62.0, 24.0, 0.56, 0.15, 0.11), "нагрузка 2.0"),
    ("v10-min-kpi", (1.0, 0.84, 0.0, 24.0, 0.56, 0.15, 0.11), "KPI 0"),
    ("v11-max-kpi", (1.0, 0.84, 100.0, 24.0, 0.56, 0.15, 0.11), "KPI 100"),
    ("v12-min-tenure", (1.0, 0.84, 62.0, 0.0, 0.56, 0.15, 0.11), "стаж 0"),
    ("v13-max-tenure", (1.0, 0.84, 62.0, 600.0, 0.56, 0.15, 0.11), "стаж 600"),
    ("v14-min-satisfaction", (1.0, 0.84, 62.0, 24.0, 0.0, 0.15, 0.11), "пульс 0"),
    ("v15-max-satisfaction", (1.0, 0.84, 62.0, 24.0, 1.0, 0.15, 0.11), "пульс 1"),
    ("v16-min-missed", (1.0, 0.84, 62.0, 24.0, 0.56, 0.0, 0.11), "пропусков 1:1 нет"),
    ("v17-max-missed", (1.0, 0.84, 62.0, 24.0, 0.56, 1.0, 0.11), "все 1:1 пропущены"),
    ("v18-min-overtime", (1.0, 0.84, 62.0, 24.0, 0.56, 0.15, 0.0), "переработок нет"),
    ("v19-max-overtime", (1.0, 0.84, 62.0, 24.0, 0.56, 0.15, 1.0), "переработки 1.0"),
    ("v20-salary-clamp", (0.5, 0.84, 62.0, 24.0, 0.56, 0.15, 0.11), "оклад 0.5, зажим"),
    ("v21-workload-clamp", (1.0, 1.4, 62.0, 24.0, 0.56, 0.15, 0.11), "нагрузка 1.4, зажим"),
    ("v22-kpi-clamp", (1.0, 0.84, 20.0, 24.0, 0.56, 0.15, 0.11), "KPI 20, зажим"),
    ("v23-tenure-clamp", (1.0, 0.84, 62.0, 36.0, 0.56, 0.15, 0.11), "стаж 36, зажим"),
    ("v24-satisf-clamp", (1.0, 0.84, 62.0, 24.0, 0.3, 0.15, 0.11), "пульс 0.3, зажим"),
    ("v25-overtime-clamp", (1.0, 0.84, 62.0, 24.0, 0.56, 0.15, 0.3), "переработки 0.3, зажим"),
    ("v26-all-bad", (0.3, 2.0, 0.0, 1.0, 0.0, 1.0, 1.0), "все плохие значения"),
    ("v27-all-good", (3.0, 0.0, 100.0, 600.0, 1.0, 0.0, 0.0), "все хорошие значения"),
    ("v28-low-risk", (1.15, 0.3, 88.0, 48.0, 0.85, 0.05, 0.02), "типичный низкий риск"),
    ("v29-high-risk", (0.72, 1.55, 38.0, 6.0, 0.25, 0.6, 0.45), "типичный высокий риск"),
    ("v30-middle", (1.0, 0.9, 65.0, 30.0, 0.55, 0.2, 0.1), "середина диапазонов"),
)


def _random_vectors(count: int = 10, seed: int = 20261130) -> list[VectorSpec]:
    """Детерминированная псевдослучайная выборка валидных векторов."""
    rng = np.random.default_rng(seed)
    vectors: list[VectorSpec] = []
    for index in range(count):
        values = (
            round(float(rng.uniform(0.35, 2.2)), 2),
            round(float(rng.uniform(0.0, 2.0)), 2),
            round(float(rng.uniform(0.0, 100.0)), 1),
            float(int(rng.integers(0, 240))),
            round(float(rng.uniform(0.0, 1.0)), 2),
            round(float(rng.uniform(0.0, 1.0)), 2),
            round(float(rng.uniform(0.0, 1.0)), 2),
        )
        vectors.append((f"v{31 + index:02d}-random", values, "псевдослучайный валидный вектор"))
    return vectors


def canonical_baselines() -> dict[str, float]:
    """Медианы обучающей выборки канонического запуска (n=5000, seed=42).

    Ровно те же значения получает артефакт ``RULES`` при обучении командой из
    README, поэтому объяснения сервиса и Java-fallback совпадают.
    """
    dataset = generate(DEFAULT_N, DEFAULT_SEED)
    train_features, _, _, _ = train_test_split(
        dataset.X,
        dataset.y,
        test_size=0.2,
        random_state=DEFAULT_SEED,
        stratify=dataset.y,
    )
    return {
        name: round(float(np.median(train_features[:, index])), 6)
        for index, name in enumerate(FEATURES)
    }


def _rounded(value: float) -> float:
    """Фиксирует 9 знаков после запятой (требование контракта)."""
    return float(f"{value:.{DIGITS}f}")


def build_payload() -> dict[str, Any]:
    """Собирает содержимое ``test-vectors.json`` (детерминированно)."""
    baselines = canonical_baselines()
    model = RulesModel(baselines=baselines)
    dataset = generate(DEFAULT_N, DEFAULT_SEED)
    train_features, _, y_train, _ = train_test_split(
        dataset.X,
        dataset.y,
        test_size=0.2,
        random_state=DEFAULT_SEED,
        stratify=dataset.y,
    )
    model.fit(train_features, y_train)

    vectors: list[dict[str, Any]] = []
    for vector_id, values, note in (*_EXPLICIT_VECTORS, *_random_vectors()):
        for name, value in zip(FEATURES, values, strict=True):
            low, high = FEATURE_RANGES[name]
            if not low <= value <= high:  # pragma: no cover - защита от опечатки
                raise AssertionError(f"{vector_id}: {name}={value} вне диапазона [{low}, {high}]")
        factors = explain_one(model, np.asarray(values, dtype=np.float64), baselines)
        contributions = {
            factor.feature: _rounded(factor.contribution_pp) for factor in factors
        }
        if len(contributions) != len(FEATURES):  # pragma: no cover - инвариант 9.5
            raise AssertionError(f"{vector_id}: ожидались все 7 факторов")
        vectors.append(
            {
                "id": vector_id,
                "note": note,
                "algorithm": "RULES",
                "features": dict(
                    zip(FEATURES, (float(value) for value in values), strict=True)
                ),
                "expected_probability": _rounded(rules_probability_one(np.asarray(values))),
                "expected_contributions": contributions,
            }
        )

    return {
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "generated_by": "keepsense_ml",
        "algorithm": "RULES",
        "tolerance": TOLERANCE,
        "feature_order": list(FEATURES),
        "rules_weights": {name: RULES_WEIGHTS[name] for name in FEATURES},
        "rules_parameters": RULES_PARAMETERS,
        "rules_components": COMPONENT_BY_FEATURE,
        "baselines": baselines,
        "baselines_source": (
            "медиана обучающей выборки: synthetic(n=5000, seed=42), "
            "train-сплит 80/20 (random_state=42, stratify=y)"
        ),
        "contribution_method": (
            "occlusion: (P(x) - P(x с признаком i, заменённым на baseline_i)) * 100"
        ),
        "direction_rule": "UP, если contribution_pp > 0, иначе DOWN",
        "vectors": vectors,
    }


def render(payload: dict[str, Any]) -> str:
    """Сериализация файла: UTF-8, отступ 2, ключи в порядке построения."""
    return json.dumps(payload, ensure_ascii=False, indent=2) + "\n"


def main(argv: list[str] | None = None) -> int:
    """Пишет файл; с ``--check`` только сверяет его с кодом."""
    parser = argparse.ArgumentParser(description="Тест-векторы RULES (ТЗ 9.8)")
    parser.add_argument("--output", type=Path, default=OUTPUT_PATH, help="путь к JSON")
    parser.add_argument("--check", action="store_true", help="не писать, а проверить актуальность")
    args = parser.parse_args(argv)

    payload = build_payload()
    text = render(payload)
    output: Path = args.output
    if args.check:
        if not output.is_file() or output.read_text(encoding="utf-8") != text:
            print(f"Файл {output} устарел: перегенерируйте без --check", file=sys.stderr)
            return 1
        print(f"OK: {output} актуален ({len(payload['vectors'])} векторов)")
        return 0
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(text, encoding="utf-8")
    print(f"Записано {len(payload['vectors'])} векторов: {output}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
