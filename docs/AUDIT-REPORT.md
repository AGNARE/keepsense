# KeepSense — аудит фактического состояния

Дата срезки: 2026-12-01, 20:10 (+06:00). Репозиторий: `C:\Users\Tima\Projects\keepsense`, ветка `master`, последний коммит на момент начала аудита — `268fbad`.
Всё, что ниже, получено из репозитория и прогонов на текущей машине (Windows, JDK 21.0.9, Python 3.14 через `uv`, Node 22.23, встроенный PostgreSQL 16.4). Где проверка не выполнялась — так и написано: **НЕ ПРОВЕРЕНО**.

---

## 1. Сводка

**Что запускается (проверено запуском):**
- backend: Spring Boot 3.5.16, Java 21, профиль `demo,dev`, порт 8081, встроенный PostgreSQL 16.4 на 54329 — `GET /actuator/health` → 200.
- ML-сервис: FastAPI на 8001 — `GET /v1/health` → 200, 4 модели.
- frontend: собран (`npm run build`, 5.5 с) и раздаётся тем же backend по `/app/**`; проверено `GET /app/` → 200, deep link `/app/risk` → 200.
- БД: отдельного внешнего сервера нет — dev/test поднимают embedded PostgreSQL. Docker-compose есть, но **не проверено** (Docker-демон не запущен).

**Объём:** 6 миграций Flyway, 41 таблица, 101 метод-эндпоинт под `/api/v1` по извлечённым аннотациям (+ 1 SPA-forward); ручная сверка с §8 ТЗ — все обязательные присутствуют, 32 экранных React-компонента (`*Page.tsx`), 45 `<Route>`, 162 исполняемых backend-теста (90 unit + 72 IT), 120 ML-тестов, 64 frontend-теста, e2e — **0**.

**Оценка выполнения ТЗ: ~80–85%.** Функциональный цикл (данные → сигналы → риск → рекомендация → действие → согласование → итог) реализован и проверен вживую, включая ML и fallback. Не закрыты: rate limiting (NFR), CircuitBreaker/Retry к ML, UI фиксации ухода, i18n (строки в компонентах), Storybook, e2e-счётчик кликов, генерация TS-типов из OpenAPI, ArchUnit, тесты этики и NFR-TEST-3, единый `If-Match` для всех сущностей.

---

## 2. Запуск и проверка

### 2.1 Команды с нуля

```powershell
# 1) ML-сервис (:8001)
cd C:\Users\Tima\Projects\keepsense\ml
uv sync
uv run python -m keepsense_ml.train --algorithm ALL --source synthetic --n 5000 --seed 42   # уже выполнено, артефакты в ml/models
$env:ML_INTERNAL_TOKEN="dev-internal-token"
uv run uvicorn keepsense_ml.service.app:app --host 127.0.0.1 --port 8001

# 2) Backend (:8081; порт 8080 занят сторонним процессом)
cd C:\Users\Tima\Projects\keepsense\backend
$env:SERVER_PORT="8081"; $env:ML_BASE_URL="http://127.0.0.1:8001"; $env:ML_INTERNAL_TOKEN="dev-internal-token"
cmd /c "mvnw.cmd -DskipTests spring-boot:run -Dspring-boot.run.profiles=demo,dev"

# 3) Первый вход: http://localhost:8081/app/setup
#    организация + владелец owner@demo.test / Str0ngPassw0rd!, затем демо-данные создаются автоматически (~10 с)
```

Порты: backend 8081 (переменная `SERVER_PORT`), ML 8001 (`ML_BASE_URL`), embedded PostgreSQL 54329 (внутри процесса backend).
Переменные: `ML_INTERNAL_TOKEN` (обязателен для ML), `SERVER_PORT`, `ML_BASE_URL`, `MAIL_ENABLED` (по умолчанию `false`), `SPRING_DATASOURCE_*` (для внешней БД).
Docker: `deploy/docker-compose.yml`, `deploy/Dockerfile.backend`, `deploy/Dockerfile.ml` — **НЕ ПРОВЕРЕНО** (Docker Desktop не запущен, сборка образов не выполнялась).

### 2.2 Результаты прогонов

| Проверка | Команда | Итог | Время |
|---|---|---|---|
| Сборка backend + тесты + JaCoCo | `cmd /c "mvnw.cmd -B -ntp verify"` | **BUILD SUCCESS**, exit 0; 90 unit + 72 IT, failures 0, errors 0, skipped 0 | 132.4 с |
| Покрытие (JaCoCo csv) | `backend/target/site/jacoco/jacoco.csv` | instruction **75.78%** (36 045/47 567), branch **54.10%** (1 931/3 569); порог 75% пройден | — |
| Тесты ML | `uv run pytest -q` | **120 passed**, 1 warning | 67.3 с (внутри pytest 59.58 с) |
| Линт ML | `uv run ruff check .` | `All checks passed!` | 0.2 с |
| Типы ML | `uv run mypy` | `Success: no issues found in 20 source files` | 1.7 с |
| Сборка frontend | `npm run build` | успешно; JS 1 258.51 kB (358.04 kB gzip), CSS 66.55 kB | 5.5 с |
| Тесты frontend | `npm run test:run` | **11 файлов, 64 теста, все passed** | 32.7 с |
| Линт frontend | `npm run lint` (oxlint) | exit 0, **19 warnings, 0 errors** | 1.6 с |
| Типы frontend | `npm run typecheck` | чисто | ~5 с |
| e2e (Playwright) | — | **НЕТ**: конфигурации и тестов Playwright в репозитории нет; `playwright` не указан в `package.json` (модуль присутствует в `node_modules` как транзитивный/локальный) | — |
| ArchUnit | — | **НЕТ**: тестов ArchUnit в `backend/src/test` нет, хотя зависимость `archunit-junit5` объявлена в `pom.xml` | — |

### 2.3 Демо-данные

Создаются `com.keepsense.demo.DemoDataSeeder` (`@Profile("demo")`, `@EventListener(ApplicationReadyEvent)`): 3 подразделения, 27 сотрудников (24 активных + 3 ушедших), 4 проекта, задачи (часть просрочена/завершена), 60 дней часов с переработками, отсутствия, 2 месяца оценок, шаблон пульса + 2 закрытых и 1 открытый раунд, бюджет 600 000 KGS, 8 действий в разных статусах, снимки риска. Пороги риска выставляются 14/24, лимит утверждения HR — 10 000, чтобы в радаре были HIGH/MEDIUM, а у владельца — пункт «На утверждение».

Учётные записи (проверены входом):

| Роль | Логин | Пароль | Источник |
|---|---|---|---|
| OWNER | `owner@demo.test` | `Str0ngPassw0rd!` | создаётся пользователем через `/setup` |
| HR | `hr@demo.test` | `Str0ngPassw0rd!` | `DemoDataSeeder` |
| MANAGER | `manager@demo.test` | `Str0ngPassw0rd!` | `DemoDataSeeder` |
| EMPLOYEE | `employee@demo.test` | `Str0ngPassw0rd!` | `DemoDataSeeder` |

Профиль demo включается `-Dspring-boot.run.profiles=demo,dev` и выключается его отсутствием (`dev` даёт пустую организацию). Флаг `keepsense.demo.enabled` управляет только баннером «Демо-режим» (`MeService`), а не наполнением.

Фактическое число сотрудников в текущем прогоне — **31** (28 ACTIVE, 3 LEFT), потому что в ходе аудита добавлены 3 сотрудника (BR-ACT, пульс, импорт). README и `PROJECT-STATUS` говорят «27 сотрудников» — это данные сидера, без учёта владельца, HR-демо-аккаунта и добавленных вручную.

---

## 3. Статус по требованиям ТЗ

Статусы: **ГОТОВО** / **ЧАСТИЧНО** / **ЗАГЛУШКА** / **НЕТ** / **НЕ ПРОВЕРЕНО**.

### 3.1 FR-ORG

| ID | Кратко | Статус | Где | Чем проверено | Примечание |
|---|---|---|---|---|---|
| FR-ORG-1 | Справочники: подразделения (дерево до 3), должности, грейды | ГОТОВО | `org/api/OrgController.java`, `org/service/OrgFacadeImpl#createDepartment` | живой запрос `/departments`, `/departments/tree` | глубина ограничена 3 в сервисе |
| FR-ORG-2 | Карточка сотрудника | ГОТОВО | `org/api/EmployeeController.java` | живой `GET /employees/{id}` | оклад — по `salary.read` **и** для самого сотрудника (см. §7) |
| FR-ORG-3 | Смена руководителя + запрет цикла | ГОТОВО | `OrgFacadeImpl#changeManager` | **живой PATCH** руководителя с подчинённым → 409 `ORG_CYCLE` с текстом «Нельзя назначить руководителем своего подчинённого»; автотеста на цикл нет | — |
| FR-ORG-4 | Руководитель обязателен для EMPLOYEE/MANAGER | ГОТОВО | `identity/service/UserAdminService#invite` | живой `POST /users/invite` без managerId → 400 | |
| FR-ORG-5 | Поиск/фильтры/пагинация | ГОТОВО | `EmployeeController#list` | живой `GET /employees?query=…&size=…`; `ProjectsIT`/`AnalyticsIT` | по умолчанию 25, максимум 100 |
| FR-ORG-6 | Карточка 360 агрегирует вкладки | ЧАСТИЧНО | `EmployeeController#get` отдаёт только профиль; вкладки собираются на клиенте из разных эндпоинтов (`frontend/src/features/people/EmployeeCardPage.tsx`) | живой `GET /employees/{id}` | нет единого агрегирующего ответа, как в 8.2 |

### 3.2 FR-PRJ

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-PRJ-1 | Проект: CRUD, архив | ГОТОВО | `projects/api/ProjectController.java`, `ProjectService` | `ProjectsIT` (5), живой прогон |
| FR-PRJ-2 | Задача: поля, 4 статуса | ГОТОВО | `projects/domain/Task.java`, `TaskService` | `ProjectsIT`, живой S6 |
| FR-PRJ-3 | Переоткрытие → `reopen_count` + REOPENED | ГОТОВО | `TaskService#changeStatus` | `ProjectsIT` (`reopenIncrementsCounter`) |
| FR-PRJ-4 | Редактирование всех полей, мягкая архивация | ГОТОВО | `TaskController#patch`, `#archive` | `ProjectsIT` |
| FR-PRJ-5 | Канбан + dnd-kit, оптимистичное обновление | ГОТОВО (код) / НЕ ПРОВЕРЕНО (DnD вручную) | `features/projects/BoardPage.tsx` | не кликал DnD; API-часть проверена |
| FR-PRJ-6 | План-график | ГОТОВО (код) / НЕ ПРОВЕРЕНО | `features/projects/TimelinePage.tsx` | экран открывается, данные не сверял |
| FR-PRJ-7 | Права на задачи по ролям | ГОТОВО | `AccessPolicy.canAccessProject`, `TaskService` | `ProjectsIT` (`employeeCannotEditForeignTask`), живой 403 |
| FR-PRJ-8 | TaskChanged → пересчёт нагрузки | ГОТОВО | `Events.TaskChanged`, `RiskRecalculationTrigger` | косвенно: снимки риска обновлялись после задач |
| FR-PRJ-9 | Постоянная ссылка задачи | ГОТОВО | URL `/projects/{id}/tasks/{tid}` | S6: URL именно такой |
| FR-PRJ-10 | Запрет зависимостей/комментариев/спринтов | ГОТОВО (не реализованы) | — | в API таких полей нет |

### 3.3 FR-SIG

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-SIG-1 | Часы, уникальность, источники | ГОТОВО | `signals/service/TimeEntryService.java` | `SignalsIT` (5), живой POST/GET |
| FR-SIG-2 | Быстрый ввод «8 ч» | ГОТОВО | `features/time/TimePage.tsx` | визуально; клик «8.00 ч» есть |
| FR-SIG-3 | Отсутствия | ГОТОВО | `AbsenceService` | `SignalsIT`, живой GET/POST |
| FR-SIG-4 | Оценка руководителя 1–5, пакетно | ГОТОВО | `RatingController`, `ManagerRatingService` | `SignalsIT`; живой PUT (после исправления формата периода) |
| FR-SIG-5 | Рабочий календарь | ГОТОВО | `WorkingCalendar`, `CalendarController` | живой `/calendar/holidays` |
| FR-SIG-6 | `signal_snapshot` с отметками «по факту» | ГОТОВО | `SignalsFacadeImpl`, `signal_snapshot` | живой `/employees/{id}/signals` (coverage 4–7) |

### 3.4 FR-SRV

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-SRV-1 | Шаблон 3–5 вопросов Лайкерта, версия | ГОТОВО | `surveys/service/SurveyTemplateService.java` | `SurveysIT`, `GET/PUT /surveys/template` |
| FR-SRV-2 | Расписание + авторассылка раунда | ГОТОВО | `PulseScheduler`, `PulseRoundPlanner` | `PulseRoundPlannerTest`; сам джоб по расписанию **НЕ ПРОВЕРЕНО** |
| FR-SRV-3 | Один ответ на раунд, 409, черновик | ГОТОВО | `SurveyService#submit` | `SurveysIT`; живой S7 (answered=true) |
| FR-SRV-4 | Постоянный адрес `/surveys/{roundId}` | ГОТОВО | `SurveyFillPage.tsx` | S7: URL раунда |
| FR-SRV-5 | Текст об использовании ответов | ГОТОВО | `noticeText` в `pulse_template` | визуально на экране опроса |
| FR-SRV-6 | Агрегаты и порог группы | ГОТОВО | `SurveyAggregator`, `GET /surveys/results` | `SurveysIT`; UI-проверка — **НЕ ПРОВЕРЕНО** |
| FR-SRV-7 | Удовлетворённость → признак | ГОТОВО | `SatisfactionPortAdapter` | `SatisfactionPortAdapterTest` |

### 3.5 FR-1ON1

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-1ON1-1 | Назначение встречи | ГОТОВО | `oneonone/api/OneOnOneController.java` | `OneOnOneIT`; живой POST |
| FR-1ON1-2 | Статусы и действия из UI | ГОТОВО | `features/oneonone/OneOnOnesPage.tsx` | `OneOnOneIT`; UI — **НЕ ПРОВЕРЕНО** кликами |
| FR-1ON1-3 | Автопометка MISSED (7 дней) и late_confirmed (14) | ГОТОВО | `OneOnOneMissedMarker`, `OneOnOneLateConfirmTest` | unit-тесты; джоб **НЕ ПРОВЕРЕНО** |
| FR-1ON1-4 | Заметки видит только автор | ГОТОВО | `OneOnOneService` | `OneOnOneIT` |
| FR-1ON1-5 | Предложить действие из завершённой встречи | ЧАСТИЧНО | ссылка «Предложить действие» в UI; автопредзаполнение | не проверено |
| FR-1ON1-6 | `missed_1on1_ratio` без CANCELLED | ГОТОВО | `OneOnOneStatsPortAdapter` | `OneOnOneStatsPortAdapter` через unit |

### 3.6 FR-RSK

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-RSK-1 | Снимок: балл, уровень, факторы, версия, покрытие, источник | ГОТОВО | `risk/domain/RiskSnapshot.java`, `RiskService` | живой `POST /risk/{id}/recalculate` |
| FR-RSK-2 | Ночь / события / вручную | ГОТОВО (код) | `NightlyRiskRecalc`, `RiskRecalculationTrigger`, `RiskRecalcJobRunner` | событийный и ручной — живой; ночной **НЕ ПРОВЕРЕНО** |
| FR-RSK-3 | 4 алгоритма, выбор HR + подтверждение | ГОТОВО | `PUT /models/active`, `RiskService#selectAlgorithm` | живой S4: алгоритм сменился на RANDOM_FOREST |
| FR-RSK-4 | Радар с трендом/фактором/покрытием | ГОТОВО | `RiskRadarService`, `features/risk/RiskRadarPage.tsx` | живой `/risk`, скриншоты |
| FR-RSK-5 | Карточка риска + история | ГОТОВО | `GET /risk/{id}`, `RiskPanel.tsx` | живой; скриншот |
| FR-RSK-6 | Покрытие < порога → NONE | ГОТОВО | `RiskService` | живой: владелец coverage 3 → NONE, балл null |
| FR-RSK-7 | Стоимость под риском в области видимости | ГОТОВО | `GET /risk/cost` | живой: 403 менеджеру, 200 владельцу |
| FR-RSK-8 | Fallback RULES + плашка | ГОТОВО | `MlScoringClient` → `RulesScorer` | **живой прогон с остановленным ML** (см. §6) |
| FR-RSK-9 | «Что если» без сохранения | ГОТОВО | `POST /risk/simulate` | живой; `RiskIT#simulateDoesNotCreateSnapshot` |

### 3.7 FR-REC

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-REC-1 | Сегмент и предложение по матрице | ГОТОВО | `reco/service/RecoService.java` | живой `GET /employees/{id}/recommendation` |
| FR-REC-2 | Видимость OWNER/HR/MANAGER | ГОТОВО | `RecommendationsController` | permissions; живой 403 сотруднику |
| FR-REC-3 | Быстрые действия создают черновик | ГОТОВО | ссылка на `/actions/new?employee=` | живой S1/S2 (форма предзаполнена) |
| FR-REC-4 | Проверка текстов BR-ETH-1 автотестом | **НЕТ** | — | теста со стоп-словами нет; тексты вручную выглядят корректно |
| FR-REC-5 | Пороги KPI — настройки | ГОТОВО | `SettingsFacade.reco()` | `HomeQueueServiceTest`, `SettingsController` |

### 3.8 FR-ACT

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-ACT-1 | Единая сущность + справочник 9 мер | ГОТОВО | `actions/domain/HrAction.java`, `ActionTypesService` | живой `/action-types` (9) |
| FR-ACT-2 | Поля, сумма сервером, основание-снимок | ГОТОВО | `ActionService#create`, `RewardService` | живой: amount 13 500 = 15% × 90 000 |
| FR-ACT-3 | Жизненный цикл, 409 INVALID_TRANSITION | ГОТОВО | `ActionTransitions`, `ActionService` | живой: `done` из PROPOSED → 409 с текстом |
| FR-ACT-4 | Политика согласования 5.8 | ГОТОВО | `ApprovalPolicy`, `ApprovalService` | 17 unit-тестов + живые BR-ACT-1/2/3/6 |
| FR-ACT-5 | Защита от дублей | ГОТОВО | `ActionService` | живой 409 `DUPLICATE_ACTION` |
| FR-ACT-6 | Бюджет: резерв/расход/превышение | ГОТОВО | `BudgetService` | живой: reserved 46 733.65, spent 8 104.20; `ActionsIT` |
| FR-ACT-7 | Исполнение + итог | ГОТОВО | `POST /actions/{id}/done` | живой: status DONE, outcome EFFECTIVE |
| FR-ACT-8 | Followup 30/60/90 | ГОТОВО (код) | `ActionOutcomeSnapshots` | джоб **НЕ ПРОВЕРЕНО** |
| FR-ACT-9 | Напоминания и эскалации SLA | ГОТОВО (код) | `ActionSlaWatcher` | джоб **НЕ ПРОВЕРЕНО** |
| FR-ACT-10 | Экран «Действия» с вкладками | ГОТОВО | `features/actions/ActionsPage.tsx` | скриншот, живой фильтр `?tab=proposed` |
| FR-ACT-11 | Видимость по ролям | ГОТОВО | `ActionController`/`ActionMapper` | живой: сотрудник видит 1 свой BONUS с amount, без basis |
| FR-ACT-12 | `hr_action_event` на каждое изменение | ГОТОВО | `ActionEventWriter` | живой `GET /actions/{id}` (events) |

### 3.9 FR-BUD

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-BUD-1 | Бюджеты по периодам/подразделениям | ГОТОВО | `BudgetController`, `BudgetService` | живой `GET /budgets` |
| FR-BUD-2 | Лимит/резерв/расход/остаток | ГОТОВО | `BudgetService` | живой: 600 000 / 46 733.65 / 8 104.20 / 545 162.15 |
| FR-BUD-3 | Нет бюджета → блокировка | ЧАСТИЧНО | `BUDGET_NOT_SET` в коде | **НЕ ПРОВЕРЕНО** живым сценарием (в демо бюджет всегда есть) |
| FR-BUD-4 | История изменений в аудите | ГОТОВО | `BUDGET_CHANGED` | код; живой аудит содержит SETTINGS_CHANGED, BUDGET_CHANGED не наблюдал |

### 3.10 FR-OUT

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-OUT-1 | Фиксация ухода: LEFT, блокировка, отмена действий | ГОТОВО (API) / **НЕТ (UI)** | `POST /employees/{id}/exit`, `ExitService`; UI-экрана нет | живой: 200, статус LEFT, аудит `EMPLOYEE_EXIT_RECORDED` |
| FR-OUT-2 | Уходы только для метрик | ГОТОВО | `exit_event`, `OutcomeSummaryService` | частично: причины ухода не отдаются руководителю |
| FR-OUT-3 | Экран «Результаты мер» | ГОТОВО | `features/outcomes/OutcomesPage.tsx`, `GET /outcomes/summary` | живой S8 (2 клика), скриншот |

### 3.11 FR-IMP

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-IMP-1 | 4 сущности, шаблоны, русские заголовки + синонимы | ГОТОВО | `ImportController`, `ImportSchema` | `ImportIT`; живой шаблон |
| FR-IMP-2 | Мастер 3 шага + dry-run с ошибками | ГОТОВО | `ImportService`, `features/system/ImportPage.tsx` | живой S5: 2 клика, job DONE |
| FR-IMP-3 | Идемпотентность по `external_id`/e-mail | ГОТОВО | `ImportApplier` | `ImportIT` (повтор → created=0, skipped=2) |
| FR-IMP-4 | Лимиты 10 МБ/50 000, BOM, `,`/`;`, даты | ГОТОВО | `ImportParser`, `ImportService` | `ImportParserTest`, `ImportIT` (400/413) |
| FR-IMP-5 | Асинхронно, статусы, прогресс, failFast | ГОТОВО | `ImportRunner` | `ImportIT`; живой job DONE |
| FR-IMP-6 | Оклады только HR + аудит, циклы | ГОТОВО | `ImportApplier`, аудит | `ImportIT`; живой `SALARY_VIEWED` в аудите |
| FR-IMP-7 | Пересчёт после импорта | ГОТОВО | `Events.ImportCompleted` | код; эффект пересчёта **НЕ ПРОВЕРЕНО** отдельно |
| FR-IMP-8 | История импортов + отчёт CSV | ГОТОВО | `GET /imports`, `/report` | `ImportIT`, живой список |

### 3.12 FR-NTF

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-NTF-1 | In-app всегда, e-mail по флагу | ЧАСТИЧНО | `NotificationService`, `MailGateway` | in-app живой (3 записи); e-mail **НЕ ПРОВЕРЕНО** (флаг false, SMTP не настроен) |
| FR-NTF-2 | Все объявленные типы отправляются | ГОТОВО (каталог) / ЧАСТИЧНО (факт) | `NotificationCatalog`, `NotificationType` (15 типов) | `NotificationCatalogTest`; живыми проверены 3 типа |
| FR-NTF-3 | Постоянная ссылка, «прочитать все» | ГОТОВО | `NotificationController` | код + UI; живой `POST /read-all` |

### 3.13 FR-HOME

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-HOME-1 | Очередь по ролям, конкретные дела | ГОТОВО | `analytics/service/HomeQueueService.java` | живой `/home/queue` для 4 ролей (HR: 1/1/1/3; MANAGER: 2+8; OWNER: 1/3/3/2) |
| FR-HOME-2 | Счётчики меню = размеры блоков | ГОТОВО | `QueueCountsPort`, `MeService` | `AnalyticsIT`; живой `/me` совпал |
| FR-HOME-3 | Пустое состояние «Всё разобрано» | ГОТОВО | `QueuePage.tsx` | визуально |

### 3.14 FR-SET

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-SET-1 | Полный набор настроек | ГОТОВО | `SettingsService` (ключи), `features/system/SettingsPage.tsx` | живой `GET /settings`, `PUT /settings/{key}` |
| FR-SET-2 | Валидация, дефолты, описание, аудит | ГОТОВО | `SettingsService#validate` | живой аудит `SETTINGS_CHANGED` (4 записи) |
| FR-SET-3 | Пересчёт уровней после порогов | ГОТОВО | чекбокс в UI → `POST /risk/recalculate` | код; S4 фактически пересчитал |

### 3.15 FR-AUD

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| FR-AUD-1 | Перечень событий | ЧАСТИЧНО | `AuditFacade`, вызовы в модулях | живой аудит: 8 типов из 23 (`AUTH_LOGIN`, `SETTINGS_CHANGED`, `ACTION_CREATED`, `USER_INVITED`, `SALARY_VIEWED`, `MODEL_SELECTED`, `USER_ACTIVATED`, `IMPORT_COMPLETED`, `EMPLOYEE_EXIT_RECORDED`); остальные — код, **НЕ ПРОВЕРЕНО** |
| FR-AUD-2 | Один экран с фильтрами | ГОТОВО | `analytics/api/AuditController`, `AuditPage.tsx` | живой `GET /audit` |
| FR-AUD-3 | Только INSERT, 3 года | ГОТОВО | триггер `audit_log_no_update` в V1 | триггер в схеме; попытки UPDATE не проверял |

### 3.16 BR

| ID | Кратко | Статус | Где | Чем проверено |
|---|---|---|---|---|
| BR-RISK-5 | Балл сопровождается покрытием и алгоритмом | ГОТОВО | `RiskPanel.tsx`, `RiskRadarPage.tsx` | визуально |
| BR-RISK-6 | Метка происхождения данных обучения | ГОТОВО | `ModelPage.tsx` («Данные обучения: синтетические») | живой скриншот |
| BR-ACT-1 | Автор не утверждает своё | ГОТОВО | `ApprovalService#assertCanDecide` | живой: HR self-approve → 409 `SELF_ACTION_FORBIDDEN`; менеджер → 403 по permission |
| BR-ACT-2 | Мера без денег: MANAGER→HR, HR/OWNER→сразу APPROVED | ГОТОВО | `ApprovalPolicy` | живой: мера HR → APPROVED; мера OWNER → APPROVED |
| BR-ACT-3 | BONUS ≤ лимита → HR, выше → OWNER | ГОТОВО | `ApprovalPolicy` | живой: 13 500 при лимите 10 000 → HR 403 (см. §10 про текст), OWNER 200 |
| BR-ACT-4 | MANAGER выбирает только уровень, сумму считает сервер | ГОТОВО | `RewardService` | живой S2: в форме нет поля суммы; API amount рассчитан |
| BR-ACT-5 | Единственный HR → эскалация к OWNER | ЧАСТИЧНО | `ApprovalPolicy` | unit-тесты; живой сценарий с «единственным HR» не изолировал |
| BR-ACT-6 | OWNER: второй OWNER или self_approved с комментарием | ЧАСТИЧНО | `ApprovalPolicy`: `SELF_APPROVED` | живой: OWNER утвердил свою премию (200); проверка «без комментария» не делалась |
| BR-ACT-7 | SLA/пороги — настройки | ГОТОВО | `SettingsFacade.actions()` | код |
| BR-ACT-8 | Нельзя действие по LEFT | ГОТОВО | `ActionService#create` | живой: 409 `ACTION_NOT_AVAILABLE` |
| BR-ETH-1 | Нет рекомендаций о наказании/увольнении | ЧАСТИЧНО | тексты в `RecoService` | автотеста со стоп-словами **НЕТ**; тексты вручную корректны |
| BR-PRIV-1 | Сотрудник не видит свой риск | ГОТОВО | `RiskController` + `AccessPolicy` | живой: `GET /risk/{self}` → 403 |
| BR-PRIV-3 | Индивидуальные ответы не показываются | ГОТОВО | `SurveyAggregator` | код; UI агрегатов **НЕ ПРОВЕРЕНО** |

### 3.17 NFR

| ID | Кратко | Статус | Где | Примечание |
|---|---|---|---|---|
| NFR-ARCH-1 | Модульный монолит | ГОТОВО | 14 пакетов в `com.keepsense` | — |
| NFR-ARCH-2 | ML только во внутренней сети | ЧАСТИЧНО | `MlScoringClient` + token | сервис слушает `127.0.0.1`; сетевой изоляции в коде нет (внешняя ответственность) |
| NFR-ARCH-3 | SPA отдаётся backend, history fallback | ГОТОВО | `SpaForwardController`, `WebConfig` | живой `/app/` 200, `/app/risk` 200 |
| NFR-ML-INT-1 | 2с/8с, Retry ×2, CircuitBreaker 50%/30с | **ЧАСТИЧНО/НЕТ** | `MlScoringClient` — только таймауты; **аннотаций Resilience4j нет**, хотя зависимости в `pom.xml` | CircuitBreaker/Retry **НЕТ** |
| NFR-ML-INT-2 | Fallback RULES + общие векторы | ГОТОВО | `RulesScorer`, `RulesContractTest` | 40 векторов, тест зелёный |
| NFR-ML-INT-3 | `X-Internal-Token`, `X-Request-Id` | ГОТОВО | `MlScoringClient` | код + живой ML |
| NFR-ML-INT-4 | 409 при несовпадении схемы + событие мониторинга | ЧАСТИЧНО | ML отвечает 409; backend трактует как любую ошибку → fallback, отдельного события нет | — |
| NFR-ML-INT-5 | Снимок хранит алгоритм/версию/происхождение/источник/схему | ГОТОВО | `risk_snapshot`, `RiskService` | живой снимок |
| NFR-TEST-1 | JaCoCo ≥ 75% | ГОТОВО | `pom.xml` jacoco | 75.78% instruction, branch 54.10% |
| NFR-TEST-2 | Тест на каждое BR | ЧАСТИЧНО | `*Test` | покрыты BR-ACT, BR-RISK; BR-ETH и BR-PRIV отдельными тестами не оформлены |
| NFR-TEST-3 | Меню → 200, не 403 | **НЕТ** | — | автотеста нет; проверено вручную на 4 ролях |
| NFR-TEST-4 | Контракт ML общими векторами | ГОТОВО | `RulesContractTest` | 40 векторов, 1e-9 |
| NFR-PERF-1 | /risk ≤ 400 мс, батч ≤ 300 мс | НЕ ПРОВЕРЕНО | — | не замерял нагрузочно |
| NFR-PERF-2 | Импорт 50k строк ≤ 5 мин | НЕ ПРОВЕРЕНО | — | тест на 50k нет |
| NFR-SEC-1 | Argon2id, 10+ символов, список, 5 попыток/15 мин, 300 rpm | ЧАСТИЧНО | `SecurityConfig`, `PasswordPolicy`, `AuthService` | **rate limit 300 rpm НЕ РЕАЛИЗОВАН**: 350 запросов подряд → все 200 |
| NFR-SEC-2 | Нет окладов без права | ЧАСТИЧНО | разные DTO | проверено живьём: менеджер не видит чужих окладов; **сотрудник видит свой оклад**; автотеста на DTO нет |
| NFR-A11Y-1 | WCAG 2.1 AA | НЕ ПРОВЕРЕНО | — | разметка с aria есть, аудита доступности не делал |

### 3.18 ML-1…ML-6

| ID | Статус | Чем проверено |
|---|---|---|
| ML-1 | ГОТОВО | 120 pytest-тестов (границы, детерминизм, форма ответа, 401/409/422/503) |
| ML-2 | ГОТОВО | hypothesis-тесты: probability ∈ [0,1], монотонность RULES, знак вклада LOGREG |
| ML-3 | ЧАСТИЧНО | общие JSON-векторы есть; **WireMock-тестов Java↔ML нет** |
| ML-4 | ЧАСТИЧНО | замерил одиночный запрос: LOGREG 206 мс, RF 428 мс, GBC 67 мс, RULES 36 мс; батч 200 не замерял |
| ML-5 | ГОТОВО | сервис на 127.0.0.1, токен, нет эндпоинтов с обучающими данными |
| ML-6 | ГОТОВО | `/v1/metrics`, JSON-логи с версией модели |

### 3.19 UX-1…UX-12

| ID | Статус | Чем проверено |
|---|---|---|
| UX-1 (3 клика) | ГОТОВО | замерено кликами: S1=3, S2=3, S3=2, S4=4 (с диалогом, ТЗ допускает), S5=2, S6=2, S7=2, S8=2 |
| UX-2 (один главный экран) | ГОТОВО | `/` — очередь роли |
| UX-3 (меню из permissions) | ГОТОВО | `AppLayout.tsx` фильтрует по `has()`; меню OWNER/HR/EMPLOYEE отличаются |
| UX-4 (глубокие ссылки) | ГОТОВО | все фильтры/вкладки в URL; проверено на `/risk`, `/actions`, `/surveys` |
| UX-5 (предзаполнение) | ГОТОВО | форма действия заполнена сотрудником/типом/основанием |
| UX-6 (один путь к действию) | ЧАСТИЧНО | алгоритм меняется и в `/system/settings` (поле), и в `/system/model` |
| UX-7 (объяснение рядом с оценкой) | ГОТОВО | факторы + покрытие + AI на карточке |
| UX-8 (нет кодов в UI) | ЧАСТИЧНО | на `/metrics` видны бейджи `D-101` и `MET-BIZ`; коды алгоритмов заменены названиями |
| UX-9 (состояния) | ГОТОВО | скелетоны/пусто/ошибка/данные в экранах; визуально |
| UX-10 (подтверждения) | ГОТОВО | диалог пересчёта при смене модели; диалог «сверх бюджета» |
| UX-11 (единый словарь) | ГОТОВО | «Радар рисков», «Моя очередь», «Действия», «Бюджет мотивации», «Результаты мер» |
| UX-12 (тон) | ГОТОВО | тексты нейтральные; проверено чтением ресурсов |

---

## 4. Ключевые сценарии S1–S8 (проверка кликами в живом приложении)

Методика: Playwright, реальный backend :8081 с demo-данными, вход под ролью, каждый шаг — реальный клик; счётчик кликов считался в скрипте. После прогона проверял результат через API (созданное действие, статус задачи, ответ на пульс, job импорта).

| № | Сценарий | Работает | Кликов | Что именно проверено | Замечание |
|---|---|---|---|---|---|
| S1 | HR: очередь → сотрудник → предложить → отправить | **да** | **3** | создано действие `Аудит S1: план поддержки`, статус APPROVED | пороги/демо-данные: блок «Требуют решения» непуст только пока у HIGH нет действия |
| S2 | MANAGER: команда → сотрудник → премия → отправить | **да** | **3** | создано `Аудит S2: премия от руководителя` (PROPOSED), поля суммы нет | при повторном прогоне подряд блок «Команда: внимание» пустеет — это ожидаемое поведение, не дефект |
| S3 | HR: согласование → утвердить | **да** | **2** | статус в карточке «Утверждено» | — |
| S4 | HR: Система → Модель → применить | **да** | **4** (3 + подтверждение) | `risk.algorithm` = RANDOM_FOREST, снимки пересчитаны («После смены настроек») | ТЗ допускает 4-й клик диалога |
| S5 | HR: импорт CSV | **да** | **2** (выбор файла + «Загрузить») | job DONE, created=1, сотрудник `audit.import@demo.test` появился | dry-run запускается автоматически и в клики не считается |
| S6 | EMPLOYEE: моя задача → смена статуса | **да** | **2** | задача стала IN_PROGRESS | — |
| S7 | EMPLOYEE: пульс → отправить | **да** | **2** | `answered=true` | нужен сотрудник, который ещё не отвечал |
| S8 | OWNER: результаты мер → период | **да** | **2** | URL `/metrics/outcomes?period=12`, данные отрисованы | — |

Ни один сценарий не «ломается» на данных, кроме зависимости от состояния демо-данных (S1/S2 требуют непустого блока, S7 — неотвеченного сотрудника). Это свойство сценариев, а не дефекты: после сброса демо-данных все проходят.

---

## 5. Роли и права: как реализовано фактически

### 5.1 Permissions из `/api/v1/me` (живые ответы)

- **OWNER (25):** org.settings.manage, user.manage, employee.read/write, salary.read, risk.read/recalculate, model.select, reco.read, action.read/propose/approve/execute, budget.read/manage, project.read, task.read, survey.take, survey.results.read, oneonone.read, import.run, metrics.read, audit.read — все scope ALL, кроме survey.take=SELF.
- **HR (29):** то же + project.manage, task.write, timeentry.write, absence.write, survey.manage, oneonone.manage, exit.record; **нет** budget.manage.
- **MANAGER (18):** employee.read=TEAM, risk.read=TEAM, reco.read=TEAM, action.read/propose/execute=TEAM, project.read/manage=ALL, task.read/write=ALL, timeentry.write=TEAM, absence.write=TEAM, rating.write=TEAM, survey.take=SELF, survey.results.read=TEAM, oneonone.manage/read=TEAM.
- **EMPLOYEE (9):** employee.read=SELF, action.read=SELF, project.read=SELF, task.read/write=SELF, timeentry.write=SELF, absence.write=SELF, survey.take=SELF, oneonone.read=SELF.

### 5.2 Расхождения с матрицей 3.4 ТЗ

| Пункт 3.4 | В ТЗ | В коде | Оценка |
|---|---|---|---|
| Настройки организации, выбор алгоритма, пользователи | только HR (—) | **OWNER тоже** (`Role.java`) | осознанно (D-012), иначе первый запуск некому администрировать |
| Проекты: создание | HR ✓, MANAGER ✓ (свои), OWNER — | OWNER нет ✓; MANAGER `project.manage` = ALL | **живой POST /projects менеджером → 201**, владельцем становится он сам. Ограничения «только свои проекты» на создание нет — расхождение с формулировкой 3.4 «(свои)» |
| Ввод часов | HR ✓, MANAGER T, EMPLOYEE S | совпадает | — |
| Утверждение премии ≤ лимита | HR | HR | — |
| Утверждение > лимита | OWNER | OWNER | — |
| Самоутверждение OWNER | BR-ACT-6 | реализовано | — |
| Просмотр «Какие данные обо мне» | все | все (страница есть) | — |
| Сотрудник: оклад | «S (только свои премии)» (3.4) / «не видит» (5.9) | видит **свой** оклад | противоречие внутри ТЗ; реализовано как 3.4, но D-010 утверждает обратное |
| MANAGER: `rating.write` | T | есть | — |

### 5.3 AccessPolicy: где вызывается и где обходится

Единственная реализация — `identity/service/AccessPolicyImpl.java` (интерфейс в `shared/security/AccessPolicy.java`). Вызывается в сервисах: `EmployeeController` (list/get/patch), `RiskController`, `RiskRadarService`, `ActionService`/`ActionController`, `TimeEntryService`, `AbsenceService`, `ManagerRatingService`, `SurveyService`, `OneOnOneService`, `ImportService`, `OutcomeSummaryService`, `HomeQueueService`.

Обходят:
- `GET /employees/{id}/signals` — доступ по `risk.read` **или SELF** (проверка не через `assertCanAccessEmployee` в общем виде, а отдельным условием; сотрудник получает свои признаки, включая `salary_ratio`).
- `GET /notifications`, `/audit`, `/metrics/*` — защищены только permission, без scope (для audit/metrics это корректно; для notifications фильтр по пользователю есть).
- `ImportController` — проверка права `import.run` есть, но фоновые методы `ProjectsFacade/SignalsFacade` для импорта **не проходят AccessPolicy** (осознанно, фоновый поток; D-238).
- `GET /risk/{id}` для сотрудника запрещён (403) — проверено.

### 5.4 Что реально получают роли при прямых запросах (живые ответы)

| Запрос | EMPLOYEE | MANAGER | HR | OWNER |
|---|---|---|---|---|
| `GET /employees/{чужой}` | 403 | 403 (вне команды) | 200 | 200 |
| `GET /employees/{свой}` | **200, есть `salary`** | 200, есть `salary` | 200 | 200 (оклад не задан) |
| `GET /risk/{чужой}` | 403 | 403 (вне команды) | 200 | 200 |
| `GET /risk/{свой}` | **403** | 200 | 200 | 200 |
| `GET /employees/{чужой}/signals` | 403 | 403 | 200 | 200 |
| `GET /risk` (радар) | 403 | 200 (только команда: 8 из 31) | 200 | 200 |
| `GET /risk/cost` | 403 | **403** | 200 | 200 |
| `GET /users` | 403 | 403 | 200 | 200 |
| `GET /audit` | 403 | 403 | 200 | 200 |
| `GET /metrics/product` | 403 | 403 | 200 | 200 |
| `GET /actions` | 200, 0 или только свои BONUS | 200, 5 действий **без `amount`** | 200, 10 действий, 3 с суммой | 200, 10 действий, 3 с суммой |

Отдельно: сотруднику после утверждения его премии пришло действие `{amount: 3275.95, rewardLevel: "S"}` **без** `basis`, `decisionComment`, `decidedBy` — FR-ACT-11 выполнен.

### 5.5 Автотест «каждый пункт меню → 200, не 403» (NFR-TEST-3)

**НЕТ.** В репозитории нет теста, перебирающего меню/маршруты и проверяющего отсутствие 403. Есть `frontend/src/test/routes.smoke.test.tsx` — smoke-рендер страниц с MSW, не проверка прав. Вручную проверено: меню у OWNER/HR/MANAGER/EMPLOYEE различается, пунктов, ведущих на 403, при этом не наблюдал (но это ручная проверка 4 ролей, не автоматическая).

### 5.6 BR-ACT-1…8: реализация и проверка

| Правило | Реализовано | Покрыто тестом | Проверено вживую |
|---|---|---|---|
| BR-ACT-1 автор ≠ утверждающий | да, `ApprovalService` | `ApprovalPolicyTest` (17) | да: HR self-approve → 409 `SELF_ACTION_FORBIDDEN` |
| BR-ACT-2 мера без денег: HR/OWNER → сразу APPROVED | да | да | да: мера HR → APPROVED, мера OWNER → APPROVED |
| BR-ACT-3 лимит HR | да | да | да: 13 500 > 10 000 → HR 403, OWNER 200 |
| BR-ACT-4 MANAGER только уровень | да | да | да: в форме нет суммы, amount посчитан сервером |
| BR-ACT-5 единственный HR → OWNER | да | да (unit) | **нет** отдельного живого сценария |
| BR-ACT-6 единственный OWNER → self_approved | да | да | частично: OWNER утвердил свою премию; проверка «без комментария» не выполнена |
| BR-ACT-7 SLA — настройки | да | косвенно | нет |
| BR-ACT-8 по LEFT нельзя | да | да | да: 409 `ACTION_NOT_AVAILABLE` |

---

## 6. ML-подсистема по факту

**Алгоритмы.** Все четыре работают (проверено `POST /v1/score` одним и тем же вектором):

| Алгоритм | Ответ | Факторов | Верхние вклады (п.п.) | Время |
|---|---|---|---|---|
| LOGREG | P=0.529645 | 7 | missed_1on1_ratio 12.28, kpi_score 10.65 | 206 мс |
| RANDOM_FOREST | P=0.655591 | 7 | tenure_months 24.77, kpi_score 15.19 | 428 мс |
| GRADIENT_BOOSTING | P=0.467651 | 7 | tenure_months 15.61, kpi_score 8.57 | 67 мс |
| RULES | P=0.5425 | 7 | workload_index 12.33, satisfaction 6.73 | 36 мс |

Вектор: `salary_ratio=0.8, workload_index=1.3, kpi_score=45, tenure_months=9, satisfaction=0.4, missed_1on1_ratio=0.5, overtime_ratio=0.2`. RULES = 0.5425 совпадает с примером ТЗ 9.4 и тест-векторами. Объяснение occlusion возвращает 7 факторов для **всех четырёх** алгоритмов (не только для линейного).

**Выбор алгоритма** хранится в `organization_settings['risk.algorithm']` (`SettingsService`), меняется через `PUT /models/active`, снимок хранит использованный алгоритм/версию/происхождение. В живом прогоне S4 алгоритм сменился на RANDOM_FOREST и пересчитал снимки.

**Метрики из `model_card.json`** (версия 2026.11.30-2, n_train=4000, pos_rate=0.156, `bayes_ceiling_roc_auc=0.699928`):

| Алгоритм | ROC-AUC | PR-AUC | Brier | ECE(10) | Recall@top20% | Калибровка |
|---|---|---|---|---|---|---|
| LOGREG | 0.693151 | 0.317541 | 0.121884 | 0.011615 | 0.365385 | нет |
| RANDOM_FOREST | 0.672093 | 0.319295 | 0.123071 | 0.021217 | 0.378205 | isotonic |
| GRADIENT_BOOSTING | 0.661525 | 0.293652 | 0.124616 | 0.020793 | 0.378205 | isotonic |
| RULES | 0.653656 | 0.298696 | 0.132297 | 0.080518 | 0.346154 | нет |

**Fallback RULES в Java.** `risk/domain/RulesScorer.java`; общие векторы — `docs/ml-contract/test-vectors.json` (40 векторов), тест `RulesContractTest` сверяет вероятность и вклады с допуском 1e-6 (в файле `tolerance: 1e-06`), тест зелёный.

**Остановленный ML (живая проверка).** Остановил uvicorn, пересчитал сотрудника: `POST /risk/{id}/recalculate` → 200 за 0.1 с, `source=FALLBACK`, `modelVersion=rules-1.0`, `score=28`, `level=HIGH`, 5 факторов; карточка показывает источник FALLBACK. Замечание: поле `algorithm` в снимке осталось `RANDOM_FOREST` (выбранный алгоритм), хотя фактически применён RULES — данные противоречат друг другу (см. §10).

---

## 7. Отличия от ТЗ

| # | Что сделано иначе | Почему |
|---|---|---|
| 1 | Spring Boot **3.5.16**, а не 3.3.x | 3.3+ разрешён; 4.x требует миграции API |
| 2 | **Встроенный PostgreSQL** (zonky) в dev/test вместо внешнего | Docker-демона нет; для prod есть compose с postgres:16 |
| 3 | `AccessPolicy` — интерфейс в `shared`, реализация в `identity` | иначе цикл `org ↔ identity` |
| 4 | `OWNER` получил админ-права HR (D-012) | иначе первый запуск некому администрировать |
| 5 | Frontend: React 18 + RR6, но **Vite 8 и TypeScript 7** | фактические версии окружения |
| 6 | CSS: глобальные классы `ks-*` для примитивов + CSS Modules для страниц | ТЗ просит только CSS Modules |
| 7 | Демо-пороги риска 14/24 и лимит HR 10 000 | иначе все оценки LOW и S1/S3 нечего показывать |
| 8 | `SecurityConfig` — две цепочки фильтров (API и SPA) | SPA должна быть доступна анонимно |
| 9 | `GET /employees/{id}` отдаёт профиль, не агрегированную карточку 360 | вкладки грузятся отдельными запросами |
| 10 | Отчёт ошибок импорта хранится в таблице `import_error`, поле `report_path` не используется | D-236 |
| 11 | `GET /surveys/current` отдаёт конверт `{round:{...}}`, а не плоские поля | D-241 |
| 12 | Уведомления: поле `unread`, клиент ожидает `unreadCount` и считает сам | расхождение контракта, UI не ломается |

**Добавлено сверх ТЗ (scope creep):**
- `GET /signals/coverage`, `GET /departments/tree`, `GET /projects/{id}`, `DELETE` для часов/отсутствий/праздников, `GET /csrf`.
- `risk_recalc_job` (прогресс массового пересчёта) — ТЗ просит прогресс, но таблицу не описывает.
- `IdentityFacade` (M4) и `NotificationPort` (M4→M5) — инфраструктурные интерфейсы.
- Скрипт `scripts/demo-seed.ps1` (ручное наполнение) при наличии `DemoDataSeeder`.
- `GET /imports/{id}` и `/report` — есть в ТЗ, но в коде добавлен ещё `import_error`.

---

## 8. Расхождения контракта

### 8.1 Эндпоинты

Все эндпоинты раздела 8 ТЗ присутствуют. Проверено сопоставлением списка из ТЗ с извлечёнными аннотациями (101 метод под `/api/v1`).
Отдельно: `POST /imports/{entity}/dry-run` и `PUT /models/active` есть, но их не видно в наивном grep из-за `value =` и полностью квалифицированной аннотации.

**Эндпоинты в коде, которых нет в ТЗ:** `GET /csrf`, `GET /departments/tree`, `PATCH /departments/{id}`, `PATCH /org`, `GET /signals/coverage`, `GET /projects/{id}`, `DELETE /time-entries/{id}`, `GET/POST/DELETE /calendar/holidays`, `GET/POST /absences` (list), `GET /imports/{id}` (в ТЗ есть), `PUT /budgets/{id}` (в ТЗ есть), `POST /actions/{id}/reject` (в ТЗ есть через `/approve`, `/reject`).
Итого: 8 лишних методов, все — CRUD/служебные.

### 8.2 Таблицы и поля

Все **37** таблиц раздела 7 присутствуют (сверено по `CREATE TABLE`). Дополнительно: `import_error`, `risk_recalc_job`, `shedlock`, `spring_session_attributes` (последние две — инфраструктура).
Поля выборочно сверены (`task.description`, `pulse_template.notice_text`, `hr_action.basis`, `action_followup.score_delta`, `exit_event.risk_level_90d_before`, `analytics_event.route`, `audit_log.ip`) — присутствуют. Полное пополевое сравнение не делал: **НЕ ПРОВЕРЕНО**.

### 8.3 TypeScript-типы

Написаны **вручную** (`frontend/src/api/types.ts`, ~500 строк), генерации из OpenAPI нет: `openapi-typescript`/`openapi-fetch` в `package.json` отсутствуют. При этом OpenAPI доступен (`GET /v3/api-docs` → 200, 71 742 байта в dev-профиле).

---

## 9. Решения вместо отсутствующих разделов 11–16

### 9.1 Метрики и события (раздел 11)

- Решение записано в `docs/DECISIONS.md` → **D-101**.
- Таблица событий: `analytics_event` (id, organization_id, at, user_id, role, session_id, name, properties jsonb, route).
- Эндпоинты: `POST /events` (до 50), `GET /metrics/product`, `GET /metrics/business`.
- Метрики: `MET-PROD-1…8` (DAU/WAU, доля дошедших до действия, time-to-first-action, воронка, отклик пульса, покрытие, использование рекомендаций, медиана кликов), `MET-BIZ-1…6`.
- Реализация: `analytics/service/ProductMetricsService.java`, `BusinessMetricsService.java`, `AnalyticsEventService.java`; экраны `/metrics/product`, `/metrics/outcomes`.
- **Фактически:** продуктовые метрики в живом приложении пустые (`value: 0`, note «Клиентские события ещё не…»), потому что фронтенд `POST /events` не вызывает — поиск по `frontend/src` вызовов не нашёл. То есть события собираются, но клиент их не отправляет; метрика MED-PROD-8 не считается. Это дефект относительно D-101.

### 9.2 Уведомления (раздел 12)

- D-102. 15 типов в `notifications/NotificationType.java`, каталог `NotificationCatalog` с получателями и ссылками.
- In-app работает: в живом прогоне созданы `ACTION_TO_APPROVE`, `IMPORT_FINISHED`, `INVITATION_CREATED`.
- E-mail: `MailGateway` при `keepsense.mail.enabled=false` пишет в лог, не отправляет; SMTP не настроен — **НЕ ПРОВЕРЕНО**.
- Объявленных, но неотправляемых типов в каталоге нет: тест `NotificationCatalogTest` требует полного покрытия enum; вызовы в коде найдены для всех 15 типов. Фактическая отправка проверена для 3 из 15.

### 9.3 Аудит (раздел 13)

- D-103. Таблица `audit_log` + триггер запрета UPDATE/DELETE (`V1__init.sql`).
- Записываются (живой прогон): `AUTH_LOGIN`, `SETTINGS_CHANGED`, `ACTION_CREATED`, `USER_INVITED`, `USER_ACTIVATED`, `SALARY_VIEWED`, `MODEL_SELECTED`, `IMPORT_COMPLETED`, `EMPLOYEE_EXIT_RECORDED`.
- Код содержит также `AUTH_LOGIN_FAILED`, `AUTH_LOGOUT`, `AUTH_PASSWORD_CHANGED/RESET`, `USER_BLOCKED/UNBLOCKED/ROLE_CHANGED`, `EMPLOYEE_CREATED/UPDATED/MANAGER_CHANGED`, `RISK_RECALCULATED`, `ACTION_STATUS_CHANGED`, `ACTION_SELF_APPROVED`, `BUDGET_CHANGED`.
- **Дефект:** `AUTH_LOGIN_FAILED` пишется с `organization_id = NULL` (после V6 это разрешено), а `GET /audit` фильтрует по организации — такие события в журнале HR не видны. То есть вход-неудача фиксируется в БД, но не отображается.

### 9.4 Этапы и DoD (раздел 15)

- D-105: M0 каркас, M1 identity/org, M2 projects/signals, M3 ML/risk/reco, M4 actions, M5 surveys/1on1/notifications/analytics/audit, M6 imports/demo/e2e.
- DoD: зелёные `mvnw verify` + `pytest` + `npm test`, демо-сценарий этапа, запись решений, обновлённый README.
- Фактически этапы M0–M6 закрыты по коду; e2e-часть DoD (S1–S8 кликами) реализована вручную, в CI нет.

### 9.5 Прочие допущения

- Владелец получает админ-права (D-012).
- Сотрудник видит свой оклад (следствие 3.5; противоречит 5.9 и D-010).
- Пороги риска в демо 14/24, лимит HR 10 000 (D-243, D-301).
- Отчёт импорта — таблица `import_error`, не файл на диске (D-236).
- Демо-учётки `*@demo.test` с паролем `Str0ngPassw0rd!` (D-301).
- Уведомления e-mail выключены по умолчанию.

---

## 10. Известные проблемы (по убыванию серьёзности)

1. **Нет rate limiting.** `AppProperties.rateLimitPerMinute=300` объявлен, но ни один фильтр его не использует. Проверено: 350 запросов `/me` подряд → 350×200. Риск: brute-force и злоупотребление API. Воспроизведение: скрипт из §5, любой цикл >300 запросов. Оценка: 4 ч (фильтр на Caffeine/Redis + тест).
2. **CircuitBreaker/Retry к ML не реализованы.** Зависимости `resilience4j-spring-boot3` в `pom.xml` есть, аннотаций/`CircuitBreakerRegistry` в коде нет — только socket-таймауты. При «подвисании» ML каждый пересчёт ждёт до 8 с. Оценка: 4 ч.
3. **UI фиксации ухода отсутствует.** Бэкенд `POST /employees/{id}/exit` работает (проверено), но во фронтенде нет ни кнопки, ни маршрута. FR-OUT-1 закрыт только API. Оценка: 6 ч.
4. **Сотрудник видит свой оклад.** `EmployeeController` даёт `salary` при `self`, что противоречит разделу 5.9 и записи D-010. Проверено живым ответом: `salary=65519.00` для EMPLOYEE. Решение: либо убрать self-доступ к salary, либо исправить D-010 и 5.9. Оценка: 1 ч + правка документа.
5. **`AUTH_LOGIN_FAILED` не виден в журнале.** Событие пишется с `organization_id = NULL` и не попадает в `GET /audit` (фильтр по организации). Оценка: 3 ч (показывать pre-auth события HR/Owner или писать org, если пользователь известен).
6. **Снимок при fallback хранит `algorithm = выбранный`, а не RULES.** Противоречие с FR-RSK-1 («снимок хранит использованный алгоритм»). Проверено: `source=FALLBACK`, `algorithm=RANDOM_FOREST`, `modelVersion=rules-1.0`. Оценка: 2 ч.
7. **Текст ошибки BR-ACT-3 вводит в заблуждение.** При попытке HR утвердить премию выше лимита (автор — владелец) возвращается 403 «Самоутверждение доступно только единственному владельцу организации» вместо «Утверждать может владелец». Код статуса верный, текст — нет. Оценка: 1 ч.
8. **Rate limiting и `If-Match` только для задач.** `version`/`If-Match` поддержан в `TaskController`, но не в `PATCH /employees`, `PUT /budgets`, `PUT /settings`, переходах действий — конкурентные изменения там не отслеживаются. Оценка: 6 ч.
9. **`Idempotency-Key` только у действий.** `POST /imports` заголовок не читает (ТЗ 6.6). Практический риск невелик из-за идемпотентности строк. Оценка: 3 ч.
10. **Продуктовые метрики пустые.** Фронтенд не отправляет `POST /events`; `MET-PROD-1…8` в живом приложении = 0. Оценка: 3 ч (хук аналитики на роутер/клики).
11. **Нет тестов ArchUnit, NFR-TEST-3 и ORG_CYCLE.** Границы модулей декларированы в `docs/DEV-GUIDE.md`, но не проверяются; меню→403 и цикл оргструктуры автотестами не закрыты (цикл проверен вручную). Оценка: 8 ч.
12. **Нет e2e-инфраструктуры.** Playwright не в `package.json`, конфигурации нет; S1–S8 проверены ad-hoc скриптом (удалён). Оценка: 12 ч.
13. **i18n не работает.** `i18next`/`react-i18next` в зависимостях, но `useTranslation` не используется — все строки в компонентах. Оценка: 16–24 ч.
14. **Нет OpenAPI-генерации типов.** Ручные типы могут расходиться с сервером (уже есть примеры: `unread` vs `unreadCount`, `period` формат). Оценка: 6 ч.
15. **Storybook отсутствует.** ТЗ 10.1 требует витрину UI-kit. Оценка: 8 ч.
16. **Нет JSON-логов через logstash-encoder.** В prod-профиле JSON собирается строковым pattern'ом `application.yml` (экранирование кавычек в сообщении хрупкое). Оценка: 2 ч.
17. **`/actuator/prometheus` отсутствует.** Экспонент настроен в yml, но `micrometer-registry-prometheus` не подключён: живой ответ 404. Оценка: 1 ч.
18. **Демо-данные зависят от прогона.** S1/S2 требуют непустых блоков, S7 — неотвеченного сотрудника; при повторных прогонах без сброса сценарии «пустеют». Оценка: 2 ч (сид-скрипт для сброса).
19. **`GET /risk` не умеет поиск по имени** — поиск на клиенте по загруженной странице (в UI подписано). Оценка: 2 ч.
20. **`budget.currency` и `hr_action.currency` дублируются**; при смене валюты организации старые записи остаются в прежней валюте — сумма с разными валютами суммируется как одна. Оценка: 3 ч.

---

## 11. Качество кода и долг

- **Покрытие:** JaCoCo instruction 75.78%, branch 54.10% (`target/site/jacoco/jacoco.csv`); порог 75% проходит, branch-покрытие заметно ниже.
- **Линтеры:** oxlint 0 errors / 19 warnings; ruff и mypy (strict) чисто; Checkstyle/PMD не настроены; Spotless-плагин объявлен, но `spotless:check` в `verify` не выполняется — форматирование не проверяется.
- **ArchUnit:** зависимость есть, тестов нет → правила 6.3 (контроллер не ходит в репозиторий, модули только через фасады, `shared` без домена) не проверяются автоматически. Ручной смотр: контроллеры в основном тонкие, но `EmployeeController` содержит маппинг и бизнес-проверку, `OrgController` — тоже.
- **Логика в контроллерах:** `EmployeeController#toDto` (маппинг + проверка видимости оклада), `RiskController#models` (сборка DTO), `HomeQueueController` (тонкий). Не критично, но нарушает «контроллер без логики».
- **Логика на клиенте:** фильтрация «мои поощрения» (`MyRewardsPage` фильтрует `GET /actions` на клиенте по статусу и employeeId — бэкенд отдаёт только один `status`), клиентский поиск в радаре, расчёт unread-уведомлений.
- **Захардкоженные значения, которые по ТЗ — настройки:**
  - `RiskService.REPLACEMENT_MONTHS` (2/3/5/8) — ТЗ 5.11 требует настройку организации; реализовано константой (дублируется в `RiskRadarService`).
  - `RiskService` подставляет `modelVersion="rules-1.0"` строкой.
  - `DemoDataSeeder` хардкодит 14/24 и 10 000 (демо, допустимо).
  - `Knowledge`/SLA-дефолты берутся из `AppProperties`, но часть лимитов (30/60/90 дней followup) — константы.
  - `Experience`-порог группы пульса берётся из `SettingsFacade.surveys()` — корректно.
- **Дублирование кода:** `OrgFacadeImpl.departments` и `OrgController` DTO-маппинг; расчёт стоимости под риском реализован дважды (`RiskService#costUnderRisk` и `RiskRadarService#costUnderRisk`).
- **Мёртвые зависимости:** `i18next`, `react-i18next` (не используются), `archunit-junit5` (нет тестов), `logback` JSON-энкодер отсутствует, `resilience4j` не используется по назначению, `shedlock` используется.

---

## 12. Что осталось и приоритеты

**Минимум, чтобы показывать продукт (≈20 ч):**
1. Rate limiting (4 ч) — закрывает NFR-SEC-1 и снимает риск «положили API на демо».
2. UI фиксации ухода (6 ч) — FR-OUT-1 полностью.
3. Исправить видимость оклада сотрудника и синхронизировать D-010/5.9 (1 ч).
4. Показать pre-auth события в журнале (3 ч).
5. CircuitBreaker/Retry к ML (4 ч) — устойчивость демо при падении ML.
6. Поправить текст ошибки BR-ACT-3 и `algorithm` при fallback (3 ч).

**План развития (можно объявить честно, ≈40–60 ч):**
- e2e Playwright S1–S8 с подсчётом кликов и сканом DOM на коды.
- i18n (все строки в ресурсы), Storybook, OpenAPI-генерация типов.
- ArchUnit + NFR-TEST-3 + тест стоп-слов BR-ETH-1.
- If-Match для всех изменяемых сущностей, `Idempotency-Key` для импорта.
- Клиентская отправка `POST /events`, чтобы метрики продукта были живыми.
- Prometheus-реестр, JSON-логи через logstash-encoder, нагрузочные тесты (NFR-PERF).

**Что стоит упростить/выкинуть:**
- `scripts/demo-seed.ps1` дублирует `DemoDataSeeder` — оставить один путь.
- `docs/API.md` дублирует OpenAPI и уже разошёлся с кодом (период оценок).
- `DECISIONS.md` разросся до ~245 записей, часть — история этапов, а не решения; для защиты стоит выделить «10 ключевых решений».
- Лишние CRUD-эндпоинты (`DELETE /time-entries/{id}`, `/calendar/holidays`) не описаны в ТЗ — либо описать, либо убрать из публичного контракта.

---

## 13. Карта репозитория

```
keepsense/
├─ backend/                  Spring Boot 3.5.16, Java 21, Maven wrapper
│  ├─ src/main/java/com/keepsense/
│  │  ├─ identity/           пользователи, сессии, приглашения, AccessPolicy, identity-facade — готово
│  │  ├─ org/                организация, отделы, сотрудники, календарь, OrgFacade — готово
│  │  ├─ projects/           проекты, задачи, доска, timeline, ProjectAccessPort — готово
│  │  ├─ signals/            часы, отсутствия, оценки, KPI, 7 признаков, порты — готово
│  │  ├─ risk/               снимки, ML-клиент, RULES, радар, симулятор, стоимость, джобы — готово
│  │  ├─ reco/               сегменты «риск × KPI», RecommendationPort — готово
│  │  ├─ actions/            действия, согласование, бюджет, итоги, уход — готово (UI ухода нет)
│  │  ├─ surveys/            пульс: шаблон, расписание, раунды, ответы, агрегаты — готово
│  │  ├─ oneonone/           встречи, missed-маркер, статистика — готово
│  │  ├─ imports/            CSV: шаблоны, dry-run, job, отчёты — готово
│  │  ├─ notifications/      in-app/e-mail, каталог 15 типов, джобы напоминаний — готово
│  │  ├─ analytics/          очередь, метрики, события, аудит-запрос — готово (метрики пустые)
│  │  ├─ audit/              audit_log, salary_access_log, фасад — готово
│  │  ├─ settings/           настройки организации с валидацией — готово
│  │  ├─ shared/             ошибки, пагинация, security, события, порты, конфиги — готово
│  │  └─ demo/               DemoDataSeeder — готово
│  ├─ src/main/resources/db/migration/  V1–V6 — 41 таблица
│  └─ src/test/java/         16 классов unit + 12 классов IT (162 теста)
├─ ml/                       FastAPI + sklearn: 4 модели, синтетика, occlusion, train CLI, 120 тестов
├─ frontend/                 React 18 + TS, Vite, 32 экрана, 64 теста; i18n/Storybook/e2e — нет
├─ docs/                     DECISIONS, ARCHITECTURE, API, STAGES, TEST-PLAN, DEMO, PROJECT-STATUS, screenshots
├─ deploy/                   Dockerfile.backend, Dockerfile.ml, docker-compose.yml — не проверено
├─ scripts/demo-seed.ps1     ручное наполнение (дублирует DemoDataSeeder)
├─ Makefile                  команды train/ml/backend/frontend/test/build
└─ README.md                 вход в проект, демо, галерея скриншотов
```

---

## 14. Открытые вопросы

1. **Оклад сотрудника.** Раздел 3.4 говорит «S — только свои утверждённые премии», 5.9 — «оклад не видит», запись D-010 — «не отдаётся ни в одном ответе». Сейчас отдаётся. Что считать эталоном: 5.9 или 3.4? От ответа зависит, баг это или расхождение документов.
2. **Разделы 11–16 ТЗ отсутствуют.** Метрики, уведомления, аудит, этапы и «принятые решения» восстановлены мной (D-101…D-106). Нужно подтвердить, что перечень `MET-*`, матрица получателей уведомлений и список событий аудита приемлемы как эталон.
3. **Демо-пороги и лимит HR** (14/24, 10 000) — это демонстрационная настройка. Нужно ли фиксировать заводские 33/66 и 20 000 в демо-профиле, чтобы не искажать впечатление о продукте?
4. **Профиль `demo` и миграция данных.** Демо живёт в памяти embedded PostgreSQL и стирается при рестарте; для показа «как в проде» нужен внешний PostgreSQL. Какой сценарий показа считается основным?
5. **Аудит и приватность.** Должен ли HR видеть неудачные входы по e-mail (pre-auth события)? Если да — нужен доступ к событиям без организации, что меняет модель доступа к журналу.
6. **`GET /employees/{id}` vs карточка 360.** Оставить отдельные запросы по вкладкам или сделать агрегированный ответ, как в 8.2?
7. **Число сотрудников в README** (27) не совпадает с живым (31). Обновить документацию или считать эталоном только сидер?

---

### Приложение: как воспроизвести проверки из отчёта

```powershell
cd C:\Users\Tima\Projects\keepsense\backend; cmd /c "mvnw.cmd -B -ntp verify"   # 162 теста, 132 с
cd ..\ml; uv run pytest -q                                                     # 120 тестов
cd ..\frontend; npm run test:run; npm run build; npm run lint                  # 64 теста
# запуск демо
cd ..\ml; $env:ML_INTERNAL_TOKEN="dev-internal-token"; uv run uvicorn keepsense_ml.service.app:app --port 8001
cd ..\backend; $env:SERVER_PORT="8081"; cmd /c "mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=demo,dev"
# вход: http://localhost:8081/app/setup → owner@demo.test / Str0ngPassw0rd!
```

Скриншоты живого приложения: `docs/screenshots/` (18 файлов, сняты с backend :8081 на demo-данных).
