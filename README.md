# KeepSense

Платформа удержания и мотивации: превращает рабочие данные в ранние сигналы риска,
рекомендации и управленческие решения с бюджетом, согласованием и проверкой результата.

> «Мы не ведём ваши задачи и кадры. Мы превращаем их в решения по людям и показываем, сработали ли они».

Монорепозиторий:

```
keepsense/
├─ backend/     Spring Boot 3.5 (Java 21) — модульный монолит, PostgreSQL 16, Flyway
├─ ml/          FastAPI + scikit-learn — вероятность ухода и объяснение факторов
├─ frontend/    React 18 + TypeScript (Vite), SPA под /app
├─ docs/        DECISIONS.md, DEV-GUIDE.md, ARCHITECTURE.md, контракт ML
└─ deploy/      Dockerfile + docker-compose для реального окружения
```

## Быстрый старт (Windows, без Docker)

Нужны: JDK 21, Node.js 20+, `uv` (Python 3.11+). PostgreSQL не нужен — в профиле `dev`
поднимается **встроенный PostgreSQL 16** (решение D-002).

```powershell
# 1. ML-сервис (порт 8001)
cd ml
uv sync
uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42
uv run uvicorn keepsense_ml.service.app:app --port 8001

# 2. Бэкенд (порт 8081, если 8080 занят)
cd backend
cmd /c "mvnw.cmd -DskipTests spring-boot:run"      # SERVER_PORT=8081 при занятом 8080

# 3. Фронтенд в dev-режиме (порт 5173, проксирует /api на 8081)
cd frontend
npm install
npm run dev
```

Первый запуск: откройте `http://localhost:5173/app/setup`, создайте организацию и владельца.
Дальше владелец приглашает HR и руководителей — это единственный путь создания пользователей (раздел 3.6 ТЗ).

### Сборка «как в проде» (один порт)

```powershell
cd frontend; npm run build                       # dist/
cd ../backend; cmd /c "mvnw.cmd -DskipTests package"
# frontend/dist копируется в backend/src/main/resources/static/app на этапе сборки образа (deploy/Dockerfile)
```

## Тесты

```powershell
cd backend;  cmd /c "mvnw.cmd -B verify"   # unit + интеграционные (встроенный PostgreSQL) + JaCoCo
cd ml;       uv run pytest -q
cd frontend; npm run test:run && npm run build
```

## Документация

- [docs/DECISIONS.md](docs/DECISIONS.md) — журнал решений: восстановленные разделы 11–16 ТЗ, архитектурные решения.
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — модули, потоки данных, безопасность, фоновые задачи.
- [docs/DEV-GUIDE.md](docs/DEV-GUIDE.md) — соглашения по коду backend, обязательные для всех модулей.
- [docs/DEMO.md](docs/DEMO.md) — сценарий демонстрации продукта (S1–S8).
- `docs/ml-contract/test-vectors.json` — общие векторы для Java-fallback и ML-сервиса.

## Роли

| Роль | Что делает |
|---|---|
| Владелец (`OWNER`) | бюджет, утверждение премий выше лимита HR, картина компании, результаты мер |
| HR | оператор процесса: риски, рекомендации, согласование, настройки, импорт, пользователи |
| Руководитель (`MANAGER`) | своя команда: задачи, оценка, 1:1, предложение мер и премий (без сумм) |
| Сотрудник (`EMPLOYEE`) | свои задачи, часы, пульс, встречи, мои поощрения, «Мои данные» |

Доступ определяется **permissions + scope**, а не ролью в коде: клиент получает список прав из `/api/v1/me`
и строит меню только из них (UX-3). Скрытие в интерфейсе — удобство, защита — на бэкенде
(`@PreAuthorize` + `AccessPolicy`).
