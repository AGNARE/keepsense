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

## Демо за 2 минуты (без ручного ввода данных)

```powershell
# ML-сервис
cd ml; $env:ML_INTERNAL_TOKEN="dev-internal-token"; uv run uvicorn keepsense_ml.service.app:app --port 8001

# Бэкенд в демо-профиле (встроенный PostgreSQL + автозаполнение после /setup)
cd backend; $env:SERVER_PORT="8081"; $env:ML_BASE_URL="http://127.0.0.1:8001"; $env:ML_INTERNAL_TOKEN="dev-internal-token"
cmd /c "mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=demo,dev"
```

Откройте `http://localhost:8081/app/setup`, создайте организацию (`owner@demo.test` / `Str0ngPassw0rd!`) —
через ~10 секунд появятся 27 сотрудников, 4 проекта, 120 задач, действия, пульс и снимки риска.
Дальше: «Моя очередь» → «Радар рисков» → карточка сотрудника → рекомендация → действие → результаты мер.

Профиль `dev` без `demo` даёт пустую организацию — данные вводятся вручную или импортом CSV.

## Как это выглядит

Скриншоты сняты с работающего приложения на демо-данных (профиль `demo`), без мокапов.

| Экран | Скриншот |
|---|---|
| «Моя очередь» владельца: KPI-полоса, решения, бюджет, результаты мер | ![Очередь владельца](docs/screenshots/01-queue-owner.png) |
| Радар рисков: уровень, тренд, главный фактор, покрытие, рекомендация | ![Радар рисков](docs/screenshots/02-risk-radar.png) |
| Карточка сотрудника: сигналы, факторы, покрытие, рекомендация | ![Сигналы](docs/screenshots/14-employee-signals.png) |
| Действия: вкладки, статусы, суммы только по правам | ![Действия](docs/screenshots/03-actions.png) |
| Модель: 4 алгоритма, метрики, происхождение данных | ![Модель](docs/screenshots/08-model.png) |
| Пульс-опрос: шаблон, расписание, агрегаты с порогом группы | ![Опросы](docs/screenshots/12-surveys-manage.png) |
| Импорт CSV: мастер из 3 шагов с dry-run | ![Импорт](docs/screenshots/09-import.png) |
| Результаты мер: эффективность, группы сравнения, качество модели | ![Результаты](docs/screenshots/05-outcomes.png) |

## Демо-учётные записи

Профиль `demo` создаёт по одной учётной записи на каждую роль. Пароль у всех — `Str0ngPassw0rd!`.

| Роль | E-mail | Что показывает |
|---|---|---|
| Владелец | `owner@demo.test` | бюджет, утверждение премии выше лимита HR, картина компании, результаты мер |
| HR | `hr@demo.test` | «Требуют решения», согласование, просрочка, данные и опросы, импорт, настройки, модель, журнал |
| Руководитель | `manager@demo.test` | «Моя команда», предложение меры/премии (без сумм), 1:1, оценка за месяц, свои задачи |
| Сотрудник | `employee@demo.test` | свои задачи, часы, пульс-опрос, встречи, «Мои данные» (без риска) |

Владелец дополнительно создаётся через `/setup` — используйте `owner@demo.test`, чтобы демо-учётка совпала
с уже созданной. Остальные три аккаунта создаёт наполнитель демо-данных.

**Тестовые аккаунты интеграционных тестов** (`owner@keepsense.test`, `hr@keepsense.test`,
`manager@keepsense.test`, `employee@keepsense.test`, тот же пароль) существуют только внутри
встроенной БД тестового прогона и в демо-приложении не появляются.

## Тесты

```powershell
cd backend;  cmd /c "mvnw.cmd -B verify"   # unit + интеграционные (встроенный PostgreSQL) + JaCoCo
cd ml;       uv run pytest -q
cd frontend; npm run test:run && npm run build   # 64 теста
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
