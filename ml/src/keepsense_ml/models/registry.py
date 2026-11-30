"""Реестр моделей: артефакты, версии, указатель ``current.json`` (ТЗ 9.7).

Раскладка на диске::

    /models/{ALGORITHM}/{version}/model.joblib
    /models/{ALGORITHM}/{version}/model_card.json
    /models/{ALGORITHM}/{version}/features.json
    /models/{ALGORITHM}/current.json          # указатель на актуальную версию

Версия — ``YYYY.MM.DD-N`` (UTC), где ``N`` — порядковый номер обучения за день.
Паспорт модели (``model_card.json``) — источник данных для ``GET /v1/models``:
там метрики, ``data_hash``, версии библиотек, ``baselines`` и происхождение данных.

Загрузка кешируется по паре (алгоритм, версия); кеш инвалидируется, когда
меняется ``current.json``, поэтому переобучение подхватывается без перезапуска.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import threading
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import joblib

from keepsense_ml.features import FEATURE_RANGES, FEATURE_SCHEMA_VERSION, FEATURES
from keepsense_ml.models.base import ALGORITHMS, BaseRiskModel

__all__ = [
    "ModelArtifact",
    "ModelNotAvailable",
    "Registry",
    "REQUIRED_CARD_FIELDS",
    "VERSION_PATTERN",
]

VERSION_PATTERN = re.compile(r"^(?P<date>\d{4}\.\d{2}\.\d{2})-(?P<seq>\d+)$")

#: Минимальный набор полей паспорта (ТЗ 9.4 + 9.7). Остальное — расширения.
REQUIRED_CARD_FIELDS: tuple[str, ...] = (
    "algorithm",
    "version",
    "trained_at",
    "data_origin",
    "feature_schema_version",
    "calibrated",
    "metrics",
    "n_train",
    "n_test",
    "positive_rate",
    "baselines",
    "description_ru",
)

MODEL_FILE = "model.joblib"
CARD_FILE = "model_card.json"
FEATURES_FILE = "features.json"
POINTER_FILE = "current.json"


class ModelNotAvailable(RuntimeError):
    """Артефакт модели отсутствует или повреждён → HTTP 503 ``MODEL_NOT_AVAILABLE``."""

    def __init__(self, algorithm: str, *, version: str | None = None, detail: str = "") -> None:
        self.algorithm = algorithm
        self.version = version
        self.detail = detail
        message = f"Модель {algorithm} недоступна"
        if version:
            message += f" (версия {version})"
        if detail:
            message += f": {detail}"
        super().__init__(message)


@dataclass(slots=True)
class ModelArtifact:
    """Загруженный артефакт: паспорт + готовая к предсказанию модель."""

    algorithm: str
    version: str
    directory: Path
    card: dict[str, Any]
    model: BaseRiskModel = field(repr=False)

    @property
    def baselines(self) -> dict[str, float]:
        """Медианы обучающей выборки из паспорта (ТЗ 9.5)."""
        raw = self.card.get("baselines") or self.model.baselines()
        return {name: float(raw[name]) for name in FEATURES if name in raw}

    @property
    def data_origin(self) -> str:
        return str(self.card.get("data_origin", "SYNTHETIC"))

    @property
    def calibrated(self) -> bool:
        return bool(self.card.get("calibrated", False))

    def public_card(self) -> dict[str, Any]:
        """Паспорт для ``GET /v1/models`` (полный, включая расширения)."""
        return dict(self.card)


class Registry:
    """Файловый реестр артефактов; потокобезопасен в пределах процесса."""

    def __init__(self, models_dir: Path) -> None:
        self._models_dir = Path(models_dir)
        self._lock = threading.RLock()
        #: Подпись (указатель, файл модели) → загруженный артефакт.
        self._cache: dict[
            tuple[str, str], tuple[tuple[tuple[float, int], tuple[float, int]], ModelArtifact]
        ] = {}

    # --- пути ----------------------------------------------------------
    @property
    def models_dir(self) -> Path:
        return self._models_dir

    def algorithm_dir(self, algorithm: str) -> Path:
        self._validate_algorithm(algorithm)
        return self._models_dir / algorithm

    def artifact_dir(self, algorithm: str, version: str) -> Path:
        if not VERSION_PATTERN.match(version):
            raise ValueError(f"некорректная версия модели: {version!r}")
        return self.algorithm_dir(algorithm) / version

    # --- валидация -----------------------------------------------------
    @staticmethod
    def _validate_algorithm(algorithm: str) -> None:
        if algorithm not in ALGORITHMS:
            raise ValueError(f"неизвестный алгоритм: {algorithm!r}")

    @staticmethod
    def _validate_card(card: dict[str, Any], model: BaseRiskModel) -> None:
        missing = [name for name in REQUIRED_CARD_FIELDS if name not in card]
        if missing:
            raise ValueError(f"в паспорте модели нет обязательных полей: {', '.join(missing)}")
        if card["algorithm"] != model.algorithm:
            raise ValueError(
                f"паспорт описывает {card['algorithm']}, а модель — {model.algorithm}"
            )
        if int(card["feature_schema_version"]) != FEATURE_SCHEMA_VERSION:
            raise ValueError("паспорт модели собран для другой версии схемы признаков")

    # --- версии --------------------------------------------------------
    def versions(self, algorithm: str) -> list[str]:
        """Список версий алгоритма, новые сверху."""
        directory = self.algorithm_dir(algorithm)
        if not directory.is_dir():
            return []
        found = [
            entry.name
            for entry in directory.iterdir()
            if entry.is_dir() and VERSION_PATTERN.match(entry.name)
        ]
        return sorted(found, reverse=True)

    @staticmethod
    def _today() -> str:
        return datetime.now(timezone.utc).strftime("%Y.%m.%d")

    def next_version(self, algorithm: str) -> str:
        """Следующая версия ``YYYY.MM.DD-N`` для сегодняшней даты (UTC)."""
        today = self._today()
        numbers = [
            int(match.group("seq"))
            for version in self.versions(algorithm)
            if (match := VERSION_PATTERN.match(version)) and match.group("date") == today
        ]
        return f"{today}-{max(numbers, default=0) + 1}"

    # --- запись --------------------------------------------------------
    def _reserve_version_dir(self, algorithm: str) -> tuple[str, Path]:
        """Атомарно занимает каталог версии (защита от гонки процессов)."""
        algorithm_dir = self.algorithm_dir(algorithm)
        algorithm_dir.mkdir(parents=True, exist_ok=True)
        for _ in range(16):
            version = self.next_version(algorithm)
            directory = algorithm_dir / version
            try:
                directory.mkdir()
                return version, directory
            except FileExistsError:  # pragma: no cover - редкая гонка
                continue
        raise RuntimeError(f"не удалось зарезервировать версию для {algorithm}")  # pragma: no cover

    def save(self, model: BaseRiskModel, card: dict[str, Any]) -> ModelArtifact:
        """Сохраняет модель и паспорт, переключает ``current.json``.

        :param model: обученная модель (``RulesModel`` тоже сохраняется — как fallback).
        :param card: паспорт без ``version``/``model_sha256``: они проставляются здесь.
        """
        card = dict(card)
        card.setdefault("version", self.next_version(model.algorithm))
        self._validate_card(card, model)
        version, directory = self._reserve_version_dir(model.algorithm)
        card["version"] = version

        model_path = directory / MODEL_FILE
        temporary = directory / (MODEL_FILE + ".tmp")
        joblib.dump(model, temporary)
        os.replace(temporary, model_path)
        checksum = hashlib.sha256(model_path.read_bytes()).hexdigest()
        card["model_sha256"] = checksum

        (directory / CARD_FILE).write_text(
            json.dumps(card, ensure_ascii=False, indent=2, sort_keys=False) + "\n",
            encoding="utf-8",
        )
        features_payload = {
            "algorithm": model.algorithm,
            "version": version,
            "feature_schema_version": FEATURE_SCHEMA_VERSION,
            "features": list(FEATURES),
            "ranges": {name: list(bounds) for name, bounds in FEATURE_RANGES.items()},
            "baselines": card["baselines"],
        }
        (directory / FEATURES_FILE).write_text(
            json.dumps(features_payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )

        pointer = {
            "algorithm": model.algorithm,
            "version": version,
            "updated_at": _utc_now(),
            "model_card": CARD_FILE,
            "model_sha256": checksum,
        }
        self._write_pointer(model.algorithm, pointer)

        artifact = ModelArtifact(
            algorithm=model.algorithm,
            version=version,
            directory=directory,
            card=card,
            model=model,
        )
        with self._lock:
            self._cache[(model.algorithm, version)] = (
                self._signature(model.algorithm, version),
                artifact,
            )
        return artifact

    def _write_pointer(self, algorithm: str, pointer: dict[str, Any]) -> None:
        """Пишет указатель атомарно (временный файл + ``os.replace``)."""
        target = self.algorithm_dir(algorithm) / POINTER_FILE
        temporary = target.with_suffix(".json.tmp")
        temporary.write_text(
            json.dumps(pointer, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
        os.replace(temporary, target)

    # --- чтение --------------------------------------------------------
    def _stat_pointer(self, algorithm: str) -> tuple[float, int]:
        try:
            stat = (self.algorithm_dir(algorithm) / POINTER_FILE).stat()
        except (FileNotFoundError, NotADirectoryError):
            return (0.0, 0)
        return (stat.st_mtime, stat.st_size)

    def _stat_model(self, algorithm: str, version: str) -> tuple[float, int]:
        """Подпись файла модели: изменение (в т.ч. подмена) инвалидирует кеш."""
        try:
            stat = (self.artifact_dir(algorithm, version) / MODEL_FILE).stat()
        except (FileNotFoundError, NotADirectoryError):
            return (0.0, 0)
        return (stat.st_mtime, stat.st_size)

    def _signature(
        self, algorithm: str, version: str
    ) -> tuple[tuple[float, int], tuple[float, int]]:
        return (self._stat_pointer(algorithm), self._stat_model(algorithm, version))

    def _read_pointer(self, algorithm: str) -> dict[str, Any]:
        path = self.algorithm_dir(algorithm) / POINTER_FILE
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except FileNotFoundError as exc:
            raise ModelNotAvailable(
                algorithm, detail="указатель current.json отсутствует, модель не обучена"
            ) from exc
        except json.JSONDecodeError as exc:  # pragma: no cover - повреждённый файл
            raise ModelNotAvailable(algorithm, detail="повреждён current.json") from exc
        if not isinstance(payload, dict) or "version" not in payload:
            raise ModelNotAvailable(algorithm, detail="некорректный current.json")
        return payload

    def current_version(self, algorithm: str) -> str | None:
        """Версия актуальной модели или ``None``, если модель не обучена."""
        try:
            return str(self._read_pointer(algorithm)["version"])
        except ModelNotAvailable:
            return None

    def available(self) -> dict[str, str]:
        """``{алгоритм: версия}`` по всем обученным моделям (для /v1/health)."""
        result: dict[str, str] = {}
        for algorithm in ALGORITHMS:
            version = self.current_version(algorithm)
            if version:
                result[algorithm] = version
        return result

    def load(self, algorithm: str, version: str | None = None) -> ModelArtifact:
        """Загружает артефакт (по умолчанию — актуальную версию)."""
        self._validate_algorithm(algorithm)
        pointer = self._read_pointer(algorithm)
        resolved = str(pointer["version"]) if version is None else version
        signature = self._signature(algorithm, resolved)
        key = (algorithm, resolved)
        with self._lock:
            cached = self._cache.get(key)
            if cached is not None and cached[0] == signature:
                return cached[1]

        directory = self.artifact_dir(algorithm, resolved)
        card_path = directory / CARD_FILE
        model_path = directory / MODEL_FILE
        if not card_path.is_file() or not model_path.is_file():
            raise ModelNotAvailable(
                algorithm, version=resolved, detail="файлы артефакта отсутствуют"
            )
        try:
            card = json.loads(card_path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:  # pragma: no cover
            raise ModelNotAvailable(algorithm, version=resolved, detail="повреждён паспорт") from exc
        expected = card.get("model_sha256")
        if expected and hashlib.sha256(model_path.read_bytes()).hexdigest() != expected:
            raise ModelNotAvailable(
                algorithm, version=resolved, detail="контрольная сумма model.joblib не совпала"
            )
        try:
            model = joblib.load(model_path)
        except Exception as exc:  # pragma: no cover - защита от несовместимости версий
            raise ModelNotAvailable(
                algorithm, version=resolved, detail=f"не удалось загрузить model.joblib: {exc}"
            ) from exc
        if not isinstance(model, BaseRiskModel):  # pragma: no cover
            raise ModelNotAvailable(algorithm, version=resolved, detail="неожиданный тип модели")
        model.prepare_for_inference()

        artifact = ModelArtifact(
            algorithm=algorithm,
            version=resolved,
            directory=directory,
            card=card,
            model=model,
        )
        with self._lock:
            self._cache[key] = (signature, artifact)
        return artifact

    def current(self, algorithm: str) -> ModelArtifact:
        """Актуальная модель алгоритма; нет артефакта → :class:`ModelNotAvailable`."""
        return self.load(algorithm)

    def cards(self) -> list[dict[str, Any]]:
        """Паспорта всех доступных моделей в порядке :data:`ALGORITHMS`."""
        result: list[dict[str, Any]] = []
        for algorithm in ALGORITHMS:
            try:
                result.append(self.load(algorithm).public_card())
            except ModelNotAvailable:
                continue
        return result

    def invalidate(self, algorithm: str | None = None) -> None:
        """Сбрасывает кеш загруженных моделей (после ручной правки артефактов)."""
        with self._lock:
            if algorithm is None:
                self._cache.clear()
            else:
                for key in [key for key in self._cache if key[0] == algorithm]:
                    del self._cache[key]


def _utc_now() -> str:
    """Момент времени в UTC, ISO-8601 с ``Z`` (ТЗ 6.6)."""
    return datetime.now(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")
