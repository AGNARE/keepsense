# KeepSense — архитектура

## 1. Компоненты

```
┌────────────────────┐   HTTPS    ┌──────────────────────────────────┐   JDBC   ┌───────────────┐
│ Браузер            │ ─────────▶ │ Spring Boot 3.5 (:8080)          │ ───────▶ │ PostgreSQL 16 │
│ React 18 + TS SPA  │ ◀───────── │  • REST /api/v1/**               │          └───────────────┘
└────────────────────┘   JSON     │  • статика SPA (/app/**)          │
                                  │  • планировщик, события, аудит   │   HTTP (внутр. сеть, X-Internal-Token)
                                  └───────────────┬──────────────────┘
                                                  ▼
                                  ┌──────────────────────────────────┐
                                  │ ML-сервис (FastAPI, :8001)       │
                                  │  /v1/health /v1/models           │
                                  │  /v1/score   /v1/train           │
                                  └──────────────────────────────────┘
```

- **Модульный монолит** (NFR-ARCH-1). Микросервис только ML: у него свой язык, свои артефакты и свой жизненный цикл.
- ML-сервис не знает про организацию, роли и пороги: он получает 7 готовых признаков и возвращает
  вероятность и вклады (раздел 9 ТЗ). Уровень риска считает backend по порогам организации.
- SPA раздаёт backend: `frontend/dist` → `backend/src/main/resources/static/app`, history fallback для `/app/**`.

## 2. Модули backend

| Модуль | Ответственность | Публичный интерфейс |
|---|---|---|
| `identity` | пользователи, сессии, приглашения, `AccessPolicy` | `AccessPolicy` (интерфейс в `shared`) |
| `org` | организация, подразделения, сотрудники, календарь, праздники | `OrgFacade` |
| `settings` | настройки организации (пороги, веса, лимиты, тексты) | `SettingsFacade` |
| `projects` | проекты, задачи, доска, план-график, история задач | `ProjectsFacade`, `ProjectAccessPort` |
| `signals` | часы, отсутствия, оценки, расчёт 7 признаков, KPI | `SignalsFacade` |
| `risk` | снимки риска, ML-клиент, RULES-fallback, симулятор, стоимость | `RiskFacade` |
| `reco` | сегменты «риск × KPI» и драфты действий | `RecoFacade` |
| `actions` | меры удержания и премии, согласование, бюджет, итоги, уход | `ActionsFacade` |
| `surveys` | пульс: шаблон, расписание, раунды, ответы, агрегаты | `SurveysFacade` |
| `oneonone` | встречи 1:1, автопометка пропусков | `OneOnOneFacade` |
| `imports` | CSV-импорт (dry-run, идемпотентность, отчёты) | `ImportFacade` |
| `analytics` | «Моя очередь», продуктовые/бизнес-метрики, события | `HomeQueueFacade`, `MetricsFacade` |
| `notifications` | in-app и e-mail уведомления | `NotificationFacade` |
| `audit` | журнал аудита, обращения к окладам | `AuditFacade` |

Правила зависимостей (ArchUnit): между модулями — только `*Facade` и события; `shared` не зависит
от домена; циклические зависимости запрещены; контроллер не ходит в репозиторий; сущности не выходят наружу.

## 3. Ключевые потоки

### 3.1 Пересчёт риска

```
TaskChanged / TimeEntryChanged / AbsenceChanged / ManagerRatingChanged /
SurveyAnswered / OneOnOneChanged / EmployeeChanged / ImportCompleted / SettingsChanged
        │  (@TransactionalEventListener AFTER_COMMIT)
        ▼
RiskRecalculationTrigger — окно 5 с на сотрудника (дебаунс)
        ▼
SignalsFacade.compute(orgId, employeeId) → 7 признаков + measured + coverage
        ▼
MlScoringClient (батч ≤ 200)  ── ошибка/таймаут/открытый CircuitBreaker ──▶ RulesScorer (Java fallback)
        ▼
RiskSnapshot(score, level по порогам организации, factors, algorithm, model_version, source)
        ├─▶ risk_current (материализованная ссылка для радара)
        ├─▶ recommendation (сегмент «риск × KPI»)
        └─▶ notification (если уровень изменился на HIGH)
```

Идемпотентность: снимок можно пересчитать повторно, он не изменяет прошлые снимки; `risk_current` — ссылка на последний.

### 3.2 Действие (hr_action)

```
PROPOSED ──approve──▶ APPROVED ──done──▶ DONE (итог: EFFECTIVE/PARTIAL/NOT_EFFECTIVE/UNKNOWN)
    │                    │                 └─▶ ActionOutcomeSnapshots: снимки через 30/60/90 дней
    ├──reject──▶ REJECTED (комментарий обязателен)
    └──cancel──▶ CANCELLED (комментарий обязателен)
```

Политика согласования (`ApprovalPolicy`): автор ≠ утверждающий; мера без денег от HR/OWNER — сразу
`APPROVED` (`auto_approved`); премия ≤ лимита HR — утверждает HR; выше — OWNER; единственный HR —
эскалация к OWNER; `OWNER` без второго владельца может самоутвердить с комментарием (`self_approved`).
Бюджет: утверждение резервирует сумму, `DONE` переводит в израсходованное; `BUDGET_EXCEEDED` →
409 с предложением (OWNER может утвердить сверх бюджета с комментарием).

### 3.3 Импорт CSV

```
upload → import_job(QUEUED) → парсинг (UTF-8/BOM, , или ;) →
  dry-run: валидация + сопоставление → отчёт (создать/обновить/пропустить, первые 50 ошибок)
confirm → применение (идемпотентно по external_id / e-mail) → отчёт CSV → события → пересчёт
```

## 4. Безопасность

- **Сессии**: cookie `HttpOnly`, `SameSite=Lax`, `Secure` в prod; Spring Session JDBC; idle 8 ч, абсолютный 24 ч
  (проверяется `AbsoluteSessionTimeoutFilter`).
- **CSRF**: double-submit cookie `XSRF-TOKEN` → заголовок `X-XSRF-TOKEN` (решение 16.4); исключения — `/setup`,
  `/auth/login`, `/auth/activate` (анонимные POST до сессии).
- **Пароли**: Argon2id (`Argon2PasswordEncoder`), политика ≥ 10 символов + список популярных; блокировка
  после 5 неуспешных попыток на 15 минут (по учётной записи + IP).
- **Авторизация**: `Permission` (31 код) + `Scope` (ALL/TEAM/SELF). `AccessPolicy` — единственная реализация
  правил видимости; состав команды кешируется (Caffeine) и инвалидируется при изменении оргструктуры.
- **Чувствительные данные**: `salary`/`amount` отсутствуют в JSON без `salary.read` (отдельные DTO),
  каждый просмотр оклада — в `salary_access_log` + `audit_log`. Индивидуальный риск сотруднику не отдаётся.

## 5. Фоновые задачи (ShedLock)

| Джоб | Расписание | Действие |
|---|---|---|
| `NightlyRiskRecalc` | 02:00 (таймзона организации) | полный пересчёт сигналов и риска |
| `MonthlyKpiCalc` | 1-е число, 03:00 | KPI за месяц, уведомление руководителям |
| `PulseScheduler` | ежечасно | создание раундов и рассылка |
| `PulseReminder` | ежедневно 10:00 | напоминание не ответившим |
| `OneOnOneReminder` | ежедневно 09:00 | напоминания организаторам |
| `OneOnOneMissedMarker` | ежедневно 04:00 | автопометка `MISSED` |
| `ActionSlaWatcher` | ежедневно 09:30 | напоминания и эскалации |
| `ActionOutcomeSnapshots` | ежедневно 05:00 | снимки риска 30/60/90 дней после `DONE` |
| `SessionCleanup` | ежедневно 03:30 | чистка сессий и просроченных приглашений |

## 6. ML-контракт

- `POST /v1/score` — батч ≤ 200: `{feature_schema_version, algorithm, items[{ref, features}]}` →
  `{model, results[{ref, probability, factors[]}]}`.
- Объяснение — occlusion: вклад признака = изменение вероятности при замене признака на медиану обучения.
  Работает одинаково для логистической регрессии, лесов, бустинга и правил.
- Версии и происхождение данных (`SYNTHETIC`/`REAL`) хранятся в паспорте модели и показываются на экране «Модель».
- Fallback `RULES` реализован дважды (Python и Java) и сверяется общими векторами
  `docs/ml-contract/test-vectors.json` (допуск 1e-9).
