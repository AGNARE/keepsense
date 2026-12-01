# KeepSense — карта API

Базовый путь: `/api/v1`. Аутентификация — cookie-сессия; для изменяющих запросов нужен заголовок
`X-XSRF-TOKEN` (токен из `GET /api/v1/csrf`). Ошибки — Problem JSON с `code`, `detail` (по-русски), `requestId`.
Доступ — по permission-кодам (раздел 3.2 ТЗ), клиент получает их из `GET /me`.

Обозначения: **A** — любой аутентифицированный, **P:code** — требуется permission, **S** — с учётом scope.

## Аутентификация и профиль

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/setup/status` | — | `{configured}` |
| POST | `/setup` | — | создание организации и владельца; после — 404 |
| POST | `/auth/login` | — | вход; 5 попыток / 15 мин |
| POST | `/auth/logout` | A | выход |
| POST | `/auth/activate` | — | активация по приглашению/сбросу пароля |
| POST | `/auth/password/change` | A | смена пароля |
| GET | `/csrf` | — | выдать токен CSRF клиенту |
| GET | `/me` | A | профиль, организация, `permissions[{code,scope}]`, флаги, счётчики очереди |

## Организация и люди

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/org` | A | профиль организации |
| PATCH | `/org` | P:org.settings.manage | название, валюта, таймзона, рабочие дни, норма часов |
| GET | `/departments` | A | дерево подразделений |
| POST/PATCH | `/departments[/{id}]` | P:org.settings.manage | создание/правка |
| GET | `/employees` | P:employee.read S | список: `query`, `departmentId`, `grade`, `status`, `page`, `size`, `sort` |
| GET | `/employees/{id}` | P:employee.read S | карточка профиля (оклад — только при `salary.read`, с записью в журнал) |
| PATCH | `/employees/{id}` | P:employee.write S | правка профиля, смена руководителя (цикл → 409 `ORG_CYCLE`) |
| GET | `/employees/{id}/signals` | P:risk.read S | 7 признаков, `measured`, `coverage` |
| GET | `/users` | P:user.manage | список пользователей |
| POST | `/users/invite` | P:user.manage | приглашение → `{userId, employeeId, activationPath}` |
| POST | `/users/{id}/block`, `/unblock`, `/role`, `/reset-password` | P:user.manage | управление доступом |

## Проекты и задачи

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/projects` | P:project.read | портфель |
| POST/PATCH | `/projects[/{id}]` | P:project.manage | создание/правка |
| POST | `/projects/{id}/archive` | P:project.manage | архивация |
| GET | `/projects/{id}/board` | P:project.read S | `{project, columns:[{status,count,tasks[]}], total}`, фильтры `assigneeId`, `priority`, `query` |
| GET | `/projects/{id}/timeline` | P:project.read S | план-график |
| POST | `/projects/{id}/tasks` | P:task.write S | создание задачи |
| GET | `/tasks/{id}` | P:task.read S | задача + история |
| PATCH | `/tasks/{id}` | P:task.write S | правка полей |
| POST | `/tasks/{id}/status` | P:task.write S | `{status, version}`; переход из DONE → `REOPENED` |
| POST | `/tasks/{id}/archive` | P:task.write S | мягкое удаление |
| GET | `/me/tasks` | A | мои задачи |

## Часы, отсутствия, оценки, календарь

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET/POST | `/time-entries` | P:timeentry.write S | часы (уникальность сотрудник+дата+задача) |
| GET/POST/DELETE | `/absences[/{id}]` | P:absence.write S | отсутствия |
| GET | `/ratings?period=YYYY-MM-01` | P:rating.write S | оценки команды за месяц |
| PUT | `/ratings?period=` | P:rating.write S | пакетное сохранение `{period, items:[{employeeId,rating,comment}]}` |
| GET/POST/DELETE | `/calendar/holidays` | A / P:org.settings.manage | праздники |

## Риск, модели, рекомендации

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/risk` | P:risk.read S | радар: `level`, `departmentId`, `hasActiveAction`, `sort=score,desc|trend,desc`, пагинация; `rows` + `totals` |
| GET | `/risk/{employeeId}` | P:risk.read S | `{snapshot, history[]}` |
| POST | `/risk/recalculate` | P:risk.recalculate | массовый пересчёт → `{jobId}` |
| POST | `/risk/{employeeId}/recalculate` | P:risk.recalculate S | пересчёт одного |
| GET | `/risk/jobs/{jobId}` | P:risk.recalculate | прогресс |
| POST | `/risk/simulate` | P:risk.read S | «что если» `{employeeId, features}` без сохранения |
| GET | `/risk/cost` | P:salary.read | стоимость под риском (в области видимости) |
| GET | `/models` | P:model.select | карточки ML: метрики, версия, `dataOrigin`, `active` |
| PUT | `/models/active` | P:model.select | `{algorithm, recalculate}` |
| GET | `/recommendations` | P:reco.read S | список рекомендаций |
| GET | `/employees/{id}/recommendation` | P:reco.read S | сегмент, текст, предлагаемые действия, уровень поощрения |

## Действия и бюджет (этап M4)

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/action-types` | A | справочник мер удержания |
| GET | `/actions` | P:action.read S | список: `status`, `type`, `employeeId`, `tab` |
| POST | `/actions` | P:action.propose S | создание (Idempotency-Key) |
| GET | `/actions/{id}` | P:action.read S | карточка + события |
| POST | `/actions/{id}/approve|reject|cancel|done` | P:action.approve / P:action.execute | переходы |
| GET/POST/PUT | `/budgets` | P:budget.read / P:budget.manage | бюджеты и остатки |
| POST | `/employees/{id}/exit` | P:exit.record | фиксация ухода |
| GET | `/outcomes/summary` | P:metrics.read | результаты мер и качество модели |

## Настройки, уведомления, метрики, журнал

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/settings` | P:org.settings.manage | значения + типизированные группы (`risk`, `kpi`, `reco`, `rewards`, `actions`, `surveys`) |
| PUT | `/settings/{key}` | P:org.settings.manage | `{value}` с валидацией и аудитом |
| GET | `/notifications`, `POST /notifications/{id}/read`, `POST /notifications/read-all` | A | уведомления |
| GET | `/home/queue` | A | «Моя очередь» по роли |
| GET | `/metrics/product`, `/metrics/business` | P:metrics.read | метрики |
| POST | `/events` | A | клиентская аналитика (до 50 событий) |
| GET | `/audit` | P:audit.read | журнал с фильтрами |

## Импорт CSV (этап M6)

| Метод | Путь | Доступ | Назначение |
|---|---|---|---|
| GET | `/imports/templates/{entity}` | P:import.run | шаблон (`text/csv; charset=utf-8` с BOM); `entity` — `employees`, `tasks`, `time_entries`, `absences` |
| POST | `/imports/{entity}/dry-run` | P:import.run + P:<write сущности> | пробный прогон (multipart `file`): `{total, created, updated, skipped, errors[{row,column,message}], columns[], unmappedColumns[]}`, ничего не пишет |
| POST | `/imports/{entity}`?failFast=false | P:import.run + P:<write сущности> | применение (multipart `file`) → `202` карточка задачи + `jobId`; статусы `QUEUED/RUNNING/DONE/FAILED`, прогресс в `import_job` |
| GET | `/imports` | P:import.run | история импортов (конверт `{items,page,size,total}`) |
| GET | `/imports/{id}` | P:import.run | карточка: `entity`, `status`, `total`, `createdCount`, `updatedCount`, `skippedCount`, `errorCount`, `progress`, даты и первые 50 ошибок в `errors[]` |
| GET | `/imports/{id}/report` | P:import.run | CSV ошибок (`Строка,Колонка,Ошибка`, BOM); это отчёт импорта, а не экспорт данных |

Права по сущности: `employees` → `employee.write` (+ `salary.read` при колонке «Оклад»), `tasks` → `task.write`,
`time_entries` → `timeentry.write`, `absences` → `absence.write`. Ключ идемпотентности — `external_id`
(у сотрудников также e-mail). Лимиты: 10 МБ (`413 IMPORT_TOO_LARGE`), 50 000 строк, UTF-8, разделитель `,`/`;`,
даты `YYYY-MM-DD`/`DD.MM.YYYY`; неверный формат — `400 IMPORT_INVALID_FORMAT`.

## Коды ошибок

`ACCESS_DENIED`, `UNAUTHENTICATED`, `NOT_FOUND`, `VALIDATION_FAILED`, `INVALID_TRANSITION`, `DUPLICATE_ACTION`,
`BUDGET_EXCEEDED`, `BUDGET_NOT_SET`, `ORG_CYCLE`, `ALREADY_ANSWERED`, `LAST_ADMIN`, `SELF_ACTION_FORBIDDEN`,
`CONFLICT_VERSION`, `IMPORT_TOO_LARGE`, `IMPORT_INVALID_FORMAT`, `RATE_LIMITED`, `INVALID_TOKEN`, `ACCOUNT_LOCKED`.

## Пример: полный цикл риска

```powershell
$s = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$csrf = (Invoke-WebRequest http://localhost:8081/api/v1/csrf -WebSession $s -UseBasicParsing).Content | ConvertFrom-Json
# вход
Invoke-WebRequest http://localhost:8081/api/v1/auth/login -Method POST -WebSession $s `
  -Headers @{'X-XSRF-TOKEN'=$csrf.token} -ContentType 'application/json' `
  -Body '{"email":"hr@demo.test","password":"Str0ngPassw0rd!"}' -UseBasicParsing
# пересчёт и карточка
Invoke-WebRequest "http://localhost:8081/api/v1/risk/$empId/recalculate" -Method POST -WebSession $s `
  -Headers @{'X-XSRF-TOKEN'=$csrf.token} -UseBasicParsing
Invoke-WebRequest "http://localhost:8081/api/v1/risk/$empId" -WebSession $s -UseBasicParsing
```
