"""Обучение: воспроизводимость, метрики, отчёт, CSV-источник (ТЗ 9.6, 9.7)."""

from __future__ import annotations

from pathlib import Path

import numpy as np
import pytest

from keepsense_ml.data.synthetic import generate
from keepsense_ml.models import ALGORITHMS, Registry
from keepsense_ml.models.boosting import GradientBoostingModel
from keepsense_ml.models.forest import RandomForestModel
from keepsense_ml.train import (
    REPORT_FILENAME,
    TrainRequest,
    evaluate,
    expected_calibration_error,
    main,
    recall_at_top_fraction,
    run_training,
)


def test_training_is_reproducible(tmp_path: Path) -> None:
    """Повторный запуск с теми же параметрами даёт те же метрики (допуск 1e-9)."""
    first = run_training(
        TrainRequest(
            algorithm="ALL",
            n=600,
            seed=7,
            models_dir=tmp_path / "first" / "models",
            reports_dir=tmp_path / "first" / "reports",
        )
    )
    second = run_training(
        TrainRequest(
            algorithm="ALL",
            n=600,
            seed=7,
            models_dir=tmp_path / "second" / "models",
            reports_dir=tmp_path / "second" / "reports",
        )
    )
    assert [card["algorithm"] for card in first] == list(ALGORITHMS)
    assert [card["algorithm"] for card in second] == list(ALGORITHMS)
    for left, right in zip(first, second, strict=True):
        assert left["data_hash"] == right["data_hash"]
        for metric in ("roc_auc", "pr_auc", "brier", "ece", "recall_at_top20"):
            assert left["metrics"][metric] == pytest.approx(
                right["metrics"][metric], abs=1e-9
            ), f"{left['algorithm']}.{metric}"
        assert left["metrics"]["confusion_matrix_0_5"] == right["metrics"]["confusion_matrix_0_5"]
        assert left["baselines"] == right["baselines"]
        assert left["metrics"]["bayes_ceiling_roc_auc"] == pytest.approx(
            right["metrics"]["bayes_ceiling_roc_auc"], abs=1e-9
        )


def test_artifact_contains_reproducibility_fields(tmp_path: Path) -> None:
    cards = run_training(
        TrainRequest(
            algorithm="RULES",
            n=200,
            seed=5,
            models_dir=tmp_path / "models",
            reports_dir=tmp_path / "reports",
        )
    )
    card = cards[0]
    assert card["data_hash"]
    assert card["seed"] == 5
    assert card["n"] == 200
    assert card["library_versions"]["python"]
    assert card["library_versions"]["scikit-learn"]
    assert card["bayes_ceiling_roc_auc"] > 0.5
    assert card["metrics"]["confusion_matrix_0_5"].keys() == {"tn", "fp", "fn", "tp"}
    assert (tmp_path / "reports" / REPORT_FILENAME).is_file()


def test_report_contains_all_algorithms(tmp_path: Path) -> None:
    run_training(
        TrainRequest(
            algorithm="ALL",
            n=400,
            seed=3,
            models_dir=tmp_path / "models",
            reports_dir=tmp_path / "reports",
        )
    )
    text = (tmp_path / "reports" / REPORT_FILENAME).read_text(encoding="utf-8")
    for algorithm in ALGORITHMS:
        assert f"| {algorithm} |" in text
    assert "ROC-AUC" in text
    assert "SYNTHETIC" in text


def test_calibration_method_depends_on_training_size() -> None:
    dataset = generate(1500, 42)
    small = RandomForestModel()
    small.fit(dataset.X[:800], dataset.y[:800])
    assert small.metadata().hyperparameters["calibration_method"] == "sigmoid"

    large = RandomForestModel()
    large.fit(dataset.X[:1200], dataset.y[:1200])
    assert large.metadata().hyperparameters["calibration_method"] == "isotonic"


def test_boosting_is_calibrated() -> None:
    dataset = generate(1400, 42)
    model = GradientBoostingModel()
    model.fit(dataset.X[:1000], dataset.y[:1000])
    assert model.calibrated is True
    assert model.metadata().hyperparameters["calibration_method"] in {"isotonic", "sigmoid"}


def test_ece_is_zero_for_perfect_calibration() -> None:
    labels = np.asarray([0, 1] * 500, dtype=np.int8)
    probabilities = np.full(1000, 0.5)
    assert expected_calibration_error(labels, probabilities) == pytest.approx(0.0, abs=1e-12)


def test_ece_grows_when_overconfident() -> None:
    labels = np.zeros(200, dtype=np.int8)
    probabilities = np.full(200, 0.9)
    assert expected_calibration_error(labels, probabilities) == pytest.approx(0.9, abs=1e-12)


def test_recall_at_top_fraction() -> None:
    labels = np.asarray([1, 1, 0, 0, 0, 0, 0, 0, 0, 0], dtype=np.int8)
    probabilities = np.asarray([0.9, 0.1, 0.8, 0.2, 0.15, 0.1, 0.05, 0.04, 0.03, 0.02])
    # top-20 % = 2 записи: (0.9, y=1) и (0.8, y=0) → поймана половина ушедших.
    assert recall_at_top_fraction(labels, probabilities, 0.2) == pytest.approx(0.5)


def test_evaluate_returns_all_required_metrics() -> None:
    dataset = generate(1000, 42)
    probabilities = np.linspace(0.0, 1.0, dataset.y.size)
    metrics = evaluate(dataset.y, probabilities)
    for name in ("roc_auc", "pr_auc", "brier", "ece", "recall_at_top20"):
        assert 0.0 <= metrics[name] <= 1.0
    assert metrics["n_test"] == dataset.y.size
    assert sum(metrics["confusion_matrix_0_5"].values()) == dataset.y.size


def test_train_request_validation() -> None:
    with pytest.raises(ValueError):
        TrainRequest(n=10)
    with pytest.raises(ValueError):
        TrainRequest(algorithm="CATBOOST")
    with pytest.raises(ValueError):
        TrainRequest(source="postgres")


def test_cli_trains_and_prints_table(tmp_path: Path, capsys: pytest.CaptureFixture[str]) -> None:
    code = main(
        [
            "--algorithm",
            "RULES",
            "--n",
            "200",
            "--seed",
            "42",
            "--models-dir",
            str(tmp_path / "models"),
            "--reports-dir",
            str(tmp_path / "reports"),
        ]
    )
    assert code == 0
    output = capsys.readouterr().out
    assert "RULES" in output
    assert Registry(tmp_path / "models").current("RULES").card["algorithm"] == "RULES"


def test_csv_source_marks_real_origin(tmp_path: Path) -> None:
    dataset = generate(400, 42)
    csv_path = tmp_path / "training.csv"
    dataset.frame().to_csv(csv_path, index=False)
    cards = run_training(
        TrainRequest(
            algorithm="RULES",
            source=f"csv:{csv_path}",
            models_dir=tmp_path / "models",
            reports_dir=tmp_path / "reports",
        )
    )
    assert cards[0]["data_origin"] == "REAL"
    assert cards[0]["n"] == 400
