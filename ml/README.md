# KeepSense ML-подсистема

Вычислитель вероятности ухода и объяснитель факторов (ТЗ, раздел 9). Сервис
принимает 7 готовых признаков от Java-бэкенда, возвращает вероятность `0..1` и
вклад каждого признака; хранит артефакты моделей и их паспорта.

> Быстрый старт: `uv sync` → `uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42` → `uv run pytest -q`.

## Требования

- Python 3.11–3.13 (проект проверен на 3.13; системный 3.14 не используется).
- [uv](https://docs.astral.sh/uv/) — зависимости и lock-файл.

## Состав

```
ml/
├── src/keepsense_ml/
│   ├── config.py            # env-настройки: ML_INTERNAL_TOKEN, ML_TRAIN_ENABLED, MODELS_DIR
│   ├── features.py          # FEATURES, диапазоны 5.1, валидация
│   ├── data/synthetic.py    # генератор 9.6 (детерминизм, b0/noise_sd бисекцией, data_hash)
│   ├── data/csv_source.py   # источник csv:<path> — задел 9.10
│   ├── models/              # base, logreg, forest, boosting, rules, registry
│   ├── explain.py           # occlusion-объяснение 9.5
│   ├── train.py             # CLI обучения + отчёт reports/model_comparison.md
│   └── service/             # FastAPI: security.py, app.py
├── tests/                   # pytest + hypothesis (ML-1, ML-2)
├── scripts/generate_test_vectors.py
├── models/                  # артефакты: {ALGO}/{version}/model.joblib|model_card.json|features.json
├── reports/model_comparison.md
└── docs (в корне репозитория): docs/ml-contract/test-vectors.json
```

## Запуск сервиса

```powershell
$env:ML_INTERNAL_TOKEN = "dev-token"      # обязателен, иначе 401 на всём кроме /v1/health
$env:ML_TRAIN_ENABLED = "false"           # true — разрешает POST /v1/train
uv run uvicorn keepsense_ml.service.app:app --port 8001
```

| Метод | Путь | Назначение |
|---|---|---|
| GET | `/v1/health` | без токена: `{"status":"UP","models":{...}}` |
| GET | `/v1/models` | паспорта моделей (ТЗ 9.4) |
| POST | `/v1/score` | батч до 200 записей, вероятность + 7 факторов |
| POST | `/v1/train` | только при `ML_TRAIN_ENABLED=true`, иначе 403 |
| GET | `/v1/metrics` | метрики Prometheus |

Ошибки: `401` без `X-Internal-Token`, `422` с перечислением полей, `409 SCHEMA_MISMATCH`,
`400` неизвестный алгоритм, `503 MODEL_NOT_AVAILABLE`. Заголовок `X-Request-Id`
принимается и возвращается, попадает в JSON-логи вместе с версией модели.

## Обучение

```powershell
uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42
```

`make train` — то же самое (GNU make / `make` из Git for Windows). Отчёт
`reports/model_comparison.md` перегенерируется автоматически.

Артефакты:

```
models/LOGREG/2026.11.30-1/model.joblib
models/LOGREG/2026.11.30-1/model_card.json
models/LOGREG/2026.11.30-1/features.json
models/LOGREG/current.json          # указатель на актуальную версию
```

`.joblib` намеренно не коммитится (см. `.gitignore`): бинарники воспроизводятся
командой обучения, а паспорта и указатели — текст и хранятся в репозитории.

## Контракт с Java

`docs/ml-contract/test-vectors.json` — общие тест-векторы `RULES` (≥ 25 штук:
границы, типичные значения, крайние случаи). Файл генерируется детерминированно:

```powershell
uv run python scripts/generate_test_vectors.py
```

Числа проверяются pytest-ом (те же 9 знаков после запятой) и Java-тестом
`RulesContractTest`. При изменении формул 9.8 или базовых значений файл нужно
перегенерировать и синхронизировать с Java-реализацией `RULES`.

## Качество

```powershell
uv run pytest -q        # ML-1, ML-2, контракт, воспроизводимость
uv run ruff check .     # стиль
uv run mypy            # strict для пакета
```
