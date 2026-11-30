"""Общие фикстуры тестов: обученные артефакты и HTTP-клиент.

Тесты не зависят от содержимого ``ml/models`` в репозитории: модели обучаются
один раз за сессию в временном каталоге (n=1200 — достаточно для калибровки).
"""

from __future__ import annotations

import warnings
from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from _data import TOKEN
from keepsense_ml.config import Settings
from keepsense_ml.models import ALGORITHMS, ModelArtifact, Registry
from keepsense_ml.service.app import create_app
from keepsense_ml.train import TrainRequest, run_training


@pytest.fixture(scope="session")
def trained_dir(tmp_path_factory: pytest.TempPathFactory) -> Path:
    """Каталог с моделями всех четырёх алгоритмов (обучение один раз за сессию)."""
    directory = tmp_path_factory.mktemp("trained")
    with warnings.catch_warnings():
        warnings.simplefilter("ignore")
        run_training(
            TrainRequest(
                algorithm="ALL",
                source="synthetic",
                n=1200,
                seed=42,
                models_dir=directory / "models",
                reports_dir=directory / "reports",
            )
        )
    return directory


@pytest.fixture(scope="session")
def registry(trained_dir: Path) -> Registry:
    return Registry(trained_dir / "models")


@pytest.fixture(scope="session")
def artifacts(registry: Registry) -> dict[str, ModelArtifact]:
    return {algorithm: registry.load(algorithm) for algorithm in ALGORITHMS}


@pytest.fixture(scope="session")
def client(trained_dir: Path) -> Iterator[TestClient]:
    app = create_app(
        Settings(
            internal_token=TOKEN,
            train_enabled=False,
            models_dir=trained_dir / "models",
            reports_dir=trained_dir / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client


@pytest.fixture(scope="session")
def train_enabled_client(trained_dir: Path) -> Iterator[TestClient]:
    app = create_app(
        Settings(
            internal_token=TOKEN,
            train_enabled=True,
            models_dir=trained_dir / "models",
            reports_dir=trained_dir / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client


@pytest.fixture(scope="session")
def empty_client(tmp_path_factory: pytest.TempPathFactory) -> Iterator[TestClient]:
    """Сервис без артефактов: проверка 503 MODEL_NOT_AVAILABLE."""
    directory = tmp_path_factory.mktemp("empty")
    app = create_app(
        Settings(
            internal_token=TOKEN,
            models_dir=directory / "models",
            reports_dir=directory / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client


@pytest.fixture(scope="session")
def unconfigured_client(tmp_path_factory: pytest.TempPathFactory) -> Iterator[TestClient]:
    """Сервис без ML_INTERNAL_TOKEN: любые /v1, кроме health, должны отвечать 401."""
    directory = tmp_path_factory.mktemp("unconfigured")
    app = create_app(
        Settings(
            internal_token=None,
            models_dir=directory / "models",
            reports_dir=directory / "reports",
        )
    )
    with TestClient(app, raise_server_exceptions=False) as test_client:
        yield test_client
