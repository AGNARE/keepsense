"""Обучение, оценка и публикация моделей (ТЗ 9.7).

CLI::

    python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42

Метрики на тесте: ROC-AUC, PR-AUC, Brier, ECE (10 корзин), recall@top-20 %,
матрица ошибок при пороге 0.5; для ``LOGREG`` дополнительно коэффициенты.
Паспорт каждого алгоритма фиксирует зерно, версии библиотек и ``data_hash`` —
повторный запуск с теми же параметрами даёт те же метрики.

После обучения перегенерируется ``reports/model_comparison.md``.
"""

from __future__ import annotations

import argparse
import platform
import sys
import time
from collections.abc import Sequence
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from typing import Any, Final

import joblib
import numpy as np
import sklearn
from sklearn.metrics import (
    average_precision_score,
    brier_score_loss,
    confusion_matrix,
    roc_auc_score,
)
from sklearn.model_selection import train_test_split

from keepsense_ml.config import (
    DEFAULT_MODELS_DIR,
    DEFAULT_REPORTS_DIR,
    FEATURE_SCHEMA_VERSION,
    Settings,
)
from keepsense_ml.data.csv_source import load_csv_dataset
from keepsense_ml.data.synthetic import Dataset, generate
from keepsense_ml.features import FEATURES
from keepsense_ml.models import ALGORITHMS, ModelArtifact, Registry, create_model
from keepsense_ml.models.base import BaseRiskModel

__all__ = [
    "MIN_TRAIN_N",
    "REPORT_FILENAME",
    "TEST_SIZE",
    "TrainRequest",
    "build_card",
    "evaluate",
    "expected_calibration_error",
    "library_versions",
    "main",
    "recall_at_top_fraction",
    "resolve_algorithms",
    "run_training",
]

#: Доля теста (ТЗ 9.6 п. 6: стратифицированное разбиение 80/20).
TEST_SIZE: Final[float] = 0.2

#: Минимальный размер выборки: меньше — метрики на тесте нестабильны.
MIN_TRAIN_N: Final[int] = 200

REPORT_FILENAME: Final[str] = "model_comparison.md"

#: Доля «топа» для recall@top-20 % (ТЗ 9.7).
TOP_FRACTION: Final[float] = 0.2

#: Число корзин ECE (ТЗ 9.7).
ECE_BINS: Final[int] = 10


def utc_now() -> str:
    """Текущий момент в UTC, ISO-8601 с ``Z`` (ТЗ 6.6)."""
    return datetime.now(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")


def library_versions() -> dict[str, str]:
    """Версии, без которых обучение невоспроизводимо (ТЗ 9.7)."""
    import pandas as pd

    return {
        "python": platform.python_version(),
        "scikit-learn": sklearn.__version__,
        "numpy": np.__version__,
        "pandas": pd.__version__,
        "joblib": joblib.__version__,
    }


def expected_calibration_error(
    y_true: np.ndarray, probabilities: np.ndarray, *, n_bins: int = ECE_BINS
) -> float:
    """ECE: средневзвешенная по корзинам разница «уверенность − точность»."""
    labels = np.asarray(y_true, dtype=np.float64)
    scores = np.asarray(probabilities, dtype=np.float64)
    if labels.size == 0:  # pragma: no cover - защита
        return 0.0
    edges = np.linspace(0.0, 1.0, n_bins + 1)
    bins = np.clip(np.digitize(scores, edges[1:-1]), 0, n_bins - 1)
    error = 0.0
    for index in range(n_bins):
        mask = bins == index
        if not mask.any():
            continue
        confidence = float(scores[mask].mean())
        accuracy = float(labels[mask].mean())
        error += float(mask.sum()) / labels.size * abs(accuracy - confidence)
    return error


def recall_at_top_fraction(
    y_true: np.ndarray, probabilities: np.ndarray, fraction: float = TOP_FRACTION
) -> float:
    """Доля пойманных положительных среди ``fraction`` самых рискованных записей."""
    labels = np.asarray(y_true, dtype=np.int8)
    scores = np.asarray(probabilities, dtype=np.float64)
    positives = int(labels.sum())
    if positives == 0:  # pragma: no cover - защита
        return 0.0
    top_k = max(1, int(np.ceil(fraction * labels.size)))
    top_indices = np.argsort(-scores, kind="mergesort")[:top_k]
    return float(labels[top_indices].sum()) / positives


def evaluate(y_true: np.ndarray, probabilities: np.ndarray) -> dict[str, Any]:
    """Полный набор метрик на тестовой выборке (ТЗ 9.7)."""
    labels = np.asarray(y_true, dtype=np.int8).reshape(-1)
    scores = np.clip(np.asarray(probabilities, dtype=np.float64).reshape(-1), 0.0, 1.0)
    matrix = confusion_matrix(labels, (scores >= 0.5).astype(np.int8), labels=[0, 1])
    tn, fp, fn, tp = (int(value) for value in matrix.ravel())
    return {
        "roc_auc": round(float(roc_auc_score(labels, scores)), 9),
        "pr_auc": round(float(average_precision_score(labels, scores)), 9),
        "brier": round(float(brier_score_loss(labels, scores)), 9),
        "ece": round(float(expected_calibration_error(labels, scores)), 9),
        "recall_at_top20": round(float(recall_at_top_fraction(labels, scores)), 9),
        "confusion_matrix_0_5": {"tn": tn, "fp": fp, "fn": fn, "tp": tp},
        "n_test": int(labels.size),
        "positive_rate_test": round(float(labels.mean()), 9),
    }


def resolve_algorithms(algorithm: str) -> tuple[str, ...]:
    """``ALL`` → все четыре алгоритма в порядке ТЗ 9.3."""
    code = algorithm.strip().upper()
    if code == "ALL":
        return ALGORITHMS
    if code not in ALGORITHMS:
        raise ValueError(
            f"неизвестный алгоритм: {algorithm!r}; "
            f"допустимо ALL или {', '.join(ALGORITHMS)}"
        )
    return (code,)


@dataclass(frozen=True, slots=True)
class TrainRequest:
    """Параметры обучения: одни и те же для CLI и ``POST /v1/train``."""

    algorithm: str = "ALL"
    source: str = "synthetic"
    n: int = 5000
    seed: int = 42
    models_dir: Path = DEFAULT_MODELS_DIR
    reports_dir: Path = DEFAULT_REPORTS_DIR
    requested_by: str = "CLI"

    def __post_init__(self) -> None:
        resolve_algorithms(self.algorithm)
        if self.n < MIN_TRAIN_N:
            raise ValueError(f"n должно быть >= {MIN_TRAIN_N}")
        if self.n > 200_000:
            raise ValueError("n слишком велико: максимум 200000")
        if not (self.source == "synthetic" or self.source.startswith("csv:")):
            raise ValueError("source должен быть 'synthetic' или 'csv:<путь>'")

    @property
    def data_origin(self) -> str:
        """Происхождение данных для паспорта (BR-RISK-6)."""
        return "SYNTHETIC" if self.source == "synthetic" else "REAL"


def load_dataset(request: TrainRequest) -> tuple[Dataset, str]:
    """Готовит датасет под запрос обучения."""
    if request.source == "synthetic":
        return generate(request.n, request.seed), "SYNTHETIC"
    path = Path(request.source.removeprefix("csv:")).expanduser()
    if not path.is_file():
        raise ValueError(f"файл CSV не найден: {path}")
    return load_csv_dataset(path), "REAL"


def build_card(
    *,
    request: TrainRequest,
    dataset: Dataset,
    model: BaseRiskModel,
    algorithm: str,
    metrics: dict[str, Any],
    n_train: int,
    trained_at: str,
    train_seconds: float,
) -> dict[str, Any]:
    """Паспорт модели (model card) — ТЗ 9.4, 9.7, BR-RISK-6."""
    metadata = model.metadata()
    card: dict[str, Any] = {
        "algorithm": algorithm,
        "version": "",
        "trained_at": trained_at,
        "data_origin": request.data_origin,
        "feature_schema_version": FEATURE_SCHEMA_VERSION,
        "calibrated": bool(model.calibrated),
        "metrics": metrics,
        "n_train": int(n_train),
        "n_test": int(metrics["n_test"]),
        "positive_rate": round(float(dataset.y.mean()), 9),
        "baselines": {name: round(float(value), 6) for name, value in metadata.baselines.items()},
        "description_ru": model.description_ru,
        "seed": int(request.seed),
        "n": int(dataset.n),
        "source": request.source,
        "data_hash": dataset.data_hash,
        "bayes_ceiling_roc_auc": round(float(dataset.bayes_ceiling_roc_auc), 9),
        "hyperparameters": metadata.hyperparameters,
        "library_versions": library_versions(),
        "train_seconds": round(train_seconds, 3),
        "trained_by": request.requested_by,
        "feature_names": list(FEATURES),
    }
    card.update(model.extra_card_fields())
    return card


def _format_metric(value: object, digits: int = 3) -> str:
    if isinstance(value, float):
        return f"{value:.{digits}f}"
    return str(value)


def write_report(
    registry: Registry,
    reports_dir: Path,
    *,
    request: TrainRequest,
    dataset: Dataset | None = None,
) -> Path:
    """Генерирует ``reports/model_comparison.md`` по всем доступным моделям (ТЗ 9.7)."""
    cards = registry.cards()
    lines: list[str] = [
        "# Сравнение алгоритмов риска",
        "",
        f"Сгенерировано автоматически: {utc_now()}",
        "",
    ]
    if dataset is not None:
        lines += [
            "## Данные",
            "",
            f"- Источник: `{request.source}`, происхождение: `{request.data_origin}`",
            f"- Строк: {dataset.n}, доля положительных: {dataset.positive_rate:.4f}",
            f"- `seed`: {request.seed}, `data_hash`: `{dataset.data_hash}`",
            f"- Потолок качества «оракула» (ROC-AUC): {dataset.bayes_ceiling_roc_auc:.4f}",
            f"- `b0`: {dataset.b0:.6f}, `noise_sd`: {dataset.noise_sd:.6f}",
            "",
        ]
    lines += [
        "## Метрики на тесте",
        "",
        "| Алгоритм | ROC-AUC | PR-AUC | Brier | ECE(10) | Recall@Top20% | TN | FP | FN | TP | "
        "Калибровка | Версия |",
        "|---|---|---|---|---|---|---|---|---|---|---|---|---|",
    ]
    for card in cards:
        metrics = card.get("metrics", {})
        matrix = metrics.get("confusion_matrix_0_5", {})
        lines.append(
            "| {algorithm} | {roc_auc} | {pr_auc} | {brier} | {ece} | {recall} | {tn} | {fp} "
            "| {fn} | {tp} | {calibrated} | {version} |".format(
                algorithm=card.get("algorithm", "?"),
                roc_auc=_format_metric(metrics.get("roc_auc")),
                pr_auc=_format_metric(metrics.get("pr_auc")),
                brier=_format_metric(metrics.get("brier")),
                ece=_format_metric(metrics.get("ece")),
                recall=_format_metric(metrics.get("recall_at_top20")),
                tn=matrix.get("tn", "—"),
                fp=matrix.get("fp", "—"),
                fn=matrix.get("fn", "—"),
                tp=matrix.get("tp", "—"),
                calibrated="да" if card.get("calibrated") else "нет",
                version=card.get("version", "—"),
            )
        )
    lines += [
        "",
        "## Как читать",
        "",
        "- **ROC-AUC** — потолок полезности ранжирования; сравним с «оракулом» из данных.",
        "- **PR-AUC** — при доле положительных ≈ 15 % важнее ROC-AUC: "
        "чувствителен к редкому классу.",
        "- **Brier/ECE** — калибровка вероятности; именно её бэкенд превращает "
        "в балл 0–100 (ТЗ 5.6).",
        "- **Recall@Top20%** — доля ушедших среди 20 % самых рискованных сотрудников "
        "(практический сценарий «Моя очередь»).",
        "- Метрики `RULES` получены на тех же данных, хотя модель не обучается: это проверка "
        "эвристики, а не качества обучения.",
        "- `data_origin` = `SYNTHETIC` — обучение на синтетике (ТЗ 9.1); интерфейс обязан "
        "показывать происхождение данных (BR-RISK-6).",
        "- Вклады факторов не аддитивны (ТЗ 9.5): сумма `contribution_pp` ≠ `P − P_baseline`.",
        "- Алгоритм по умолчанию — `LOGREG` (ТЗ 9.7); смена — решение HR в интерфейсе.",
        "",
    ]
    reports_dir.mkdir(parents=True, exist_ok=True)
    path = reports_dir / REPORT_FILENAME
    path.write_text("\n".join(lines), encoding="utf-8")
    return path


def run_training(request: TrainRequest) -> list[dict[str, Any]]:
    """Обучает выбранные алгоритмы, сохраняет артефакты и перегенерирует отчёт."""
    dataset, _data_origin = load_dataset(request)
    X_train, X_test, y_train, y_test = train_test_split(
        dataset.X,
        dataset.y,
        test_size=TEST_SIZE,
        random_state=request.seed,
        stratify=dataset.y,
    )
    registry = Registry(request.models_dir)
    trained_at = utc_now()
    cards: list[dict[str, Any]] = []
    for algorithm in resolve_algorithms(request.algorithm):
        model = create_model(algorithm)
        started = time.perf_counter()
        model.fit(X_train, y_train)
        probabilities = model.predict_proba(X_test)
        metrics = evaluate(y_test, probabilities)
        metrics["bayes_ceiling_roc_auc"] = round(float(dataset.bayes_ceiling_roc_auc), 9)
        card = build_card(
            request=request,
            dataset=dataset,
            model=model,
            algorithm=algorithm,
            metrics=metrics,
            n_train=int(X_train.shape[0]),
            trained_at=trained_at,
            train_seconds=time.perf_counter() - started,
        )
        artifact: ModelArtifact = registry.save(model, card)
        cards.append(artifact.public_card())
    write_report(registry, request.reports_dir, request=request, dataset=dataset)
    return cards


def _parse_args(argv: Sequence[str] | None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        prog="python -m keepsense_ml.train",
        description="Обучение моделей риска KeepSense (ТЗ 9.7)",
    )
    parser.add_argument(
        "--algorithm",
        default="ALL",
        help=f"ALL или один из {', '.join(ALGORITHMS)}",
    )
    parser.add_argument("--source", default="synthetic", help="synthetic или csv:<путь>")
    parser.add_argument("--n", type=int, default=5000, help="число строк синтетического датасета")
    parser.add_argument("--seed", type=int, default=42, help="зерно генератора и разбиения")
    parser.add_argument("--models-dir", type=Path, default=None, help="каталог артефактов")
    parser.add_argument("--reports-dir", type=Path, default=None, help="каталог отчётов")
    return parser.parse_args(argv)


def main(argv: Sequence[str] | None = None) -> int:
    """Точка входа CLI. Возвращает код возврата процесса."""
    args = _parse_args(argv)
    settings = Settings.from_env()
    try:
        request = TrainRequest(
            algorithm=args.algorithm,
            source=args.source,
            n=args.n,
            seed=args.seed,
            models_dir=args.models_dir or settings.models_dir,
            reports_dir=args.reports_dir or settings.reports_dir,
        )
        cards = run_training(request)
    except ValueError as error:
        print(f"Ошибка: {error}", file=sys.stderr)
        return 2
    except Exception as error:  # pragma: no cover - непредвиденные сбои обучения
        print(f"Обучение не выполнено: {error}", file=sys.stderr)
        return 1

    print(f"Обучено моделей: {len(cards)}; отчёт: {request.reports_dir / REPORT_FILENAME}")
    print("| Алгоритм | ROC-AUC | PR-AUC | Brier | ECE | Recall@Top20% | Версия |")
    print("|---|---|---|---|---|---|---|")
    for card in cards:
        metrics = card["metrics"]
        print(
            f"| {card['algorithm']} | {metrics['roc_auc']:.4f} | {metrics['pr_auc']:.4f} "
            f"| {metrics['brier']:.4f} | {metrics['ece']:.4f} | {metrics['recall_at_top20']:.4f} "
            f"| {card['version']} |"
        )
    return 0


if __name__ == "__main__":  # pragma: no cover - запуск как модуль
    raise SystemExit(main())
