# План тестирования и трассировка требований

Матрица: требование → где реализовано → чем проверяется. Используется на защите и в CI.

## 1. Уровни

| Уровень | Инструмент | Что проверяет |
|---|---|---|
| Unit (backend) | JUnit 5, AssertJ, Mockito | формулы (KPI, нагрузка, переработки), политики (согласование, сегменты), валидация, коды ошибок |
| Интеграционные (backend) | `AbstractIntegrationTest` + `ApiClient` (реальный HTTP, Spring Session, CSRF, PostgreSQL 16) | сквозные сценарии M0–M6, права и scope, аудит, бюджеты, переходы статусов |
| Архитектурные | ArchUnit | правила зависимостей модулей, отсутствие сущностей в API, изоляция `shared` |
| ML | pytest + hypothesis | детерминизм, отсутствие утечки, монотонность `RULES`, контракт `/v1/*`, ошибки 401/409/422/503 |
| Контракт ML↔Java | общие векторы `docs/ml-contract/test-vectors.json` | совпадение fallback-расчёта (допуск 1e-9) |
| Frontend unit | Vitest + Testing Library + MSW | права, словарь перечислений, парсинг Problem JSON, состояния экранов |
| E2E | Playwright | сценарии S1–S8 с подсчётом кликов (UX-1), отсутствие сырых кодов в DOM (UX-8) |

## 2. Трассировка

| Требование | Реализация | Тест |
|---|---|---|
| FR-ORG-3 смена руководителя, цикл | `OrgFacadeImpl.changeManager` | `EmployeesIT.cycleIsRejected` |
| FR-ORG-4 руководитель обязателен | `UserAdminService.invite` | `UsersIT.managerRequiredForEmployee` |
| FR-ORG-5 пагинация/фильтры | `EmployeeController.list` | `EmployeesIT.filtersAndPagination` |
| FR-PRJ-3 переоткрытие | `TaskService.changeStatus` | `TasksIT.reopenIncrementsCounter` |
| FR-PRJ-7 права на задачи | `AccessPolicy.canAccessProject` + сервис | `TasksIT.employeeCannotEditForeignTask` |
| FR-PRJ-8 событие → пересчёт | `Events.TaskChanged` | `RiskIT.recalculatesAfterTaskChange` |
| FR-SIG-1 уникальность часов | `TimeEntryService` | `SignalsIT.timeEntryUnique` |
| FR-SIG-4 оценки по команде | `RatingService` | `RatingsIT.ratingOnlyForTeam` |
| FR-RSK-2 пересчёт ночью/по событию/вручную | `RiskRecalcService`, `NightlyRiskRecalc` | `RiskIT.manualRecalc` |
| FR-RSK-6 недостаточно данных | `RiskService.level` | `RiskServiceTest.coverageBelowThreshold_NONE` |
| FR-RSK-8 fallback при недоступном ML | `MlScoringClient` + `RulesScorer` | `RiskIT.fallbackWhenMlDown` (WireMock) |
| FR-RSK-9 «что если» | `POST /risk/simulate` | `RiskIT.simulateDoesNotPersist` |
| BR-ACT-1 автор не утверждает | `ApprovalPolicy` | `ActionsIT.authorCannotApprove` |
| BR-ACT-3 лимит HR | `ApprovalPolicy` | `ActionsIT.bonusAboveLimitGoesToOwner` |
| BR-ACT-5 единственный HR | `ApprovalPolicy` | `ActionsIT.singleHrEscalatesToOwner` |
| BR-ACT-8 действие по ушедшему | `ActionService.create` | `ActionsIT.cannotActOnLeftEmployee` |
| FR-ACT-5 защита от дублей | `ActionService.create` | `ActionsIT.duplicateActiveAction` |
| FR-ACT-6 бюджет | `BudgetService` | `ActionsIT.budgetExceeded` |
| FR-ACT-8 снимки 30/60/90 | `ActionOutcomeSnapshots` | `ActionsIT.followupsCreated` |
| FR-SRV-3 повторный ответ | `SurveyService.submit` | `SurveysIT.cannotAnswerTwice` |
| FR-SRV-6 порог группы | `SurveyResultsService` | `SurveysIT.teamAggregateHiddenBelowThreshold` |
| FR-1ON1-3 автопометка MISSED | `OneOnOneMissedMarker` | `OneOnOneIT.missedAfterSevenDays` |
| FR-ACT-11 видимость действий | `ActionQueryService` | `ActionsIT.employeeSeesOnlyOwnBonuses` |
| BR-PRIV-1 риск не отдаётся сотруднику | `RiskController` | `RiskIT.employeeCannotReadOwnRisk` |
| NFR-SEC-2 нет окладов без права | DTO-маппинг | `SecurityDtoIT.noSalaryWithoutPermission` |
| NFR-TEST-3 меню → не 403 | `routes.ts` + `/me` | `PermissionMatrixIT.everyMenuItemIsReachable` |
| UX-8 нет кодов в UI | `shared/enums.ts` | `EnumsTest.noRawCodes` + e2e сканирование DOM |
| BR-ETH-1 запрещённые формулировки | ресурсы рекомендаций | `EthicsTest.recoTextsHaveNoPunitiveWords` |

## 3. Как запускать

```powershell
cd backend;  cmd /c "mvnw.cmd -B verify"   # 90 unit + 72 интеграционных
cd ml;       uv run pytest -q                # 120 тестов
cd frontend; npm run test:run             # 64 теста
cd frontend; npx playwright test        # после npm run e2e:install
```

## 4. Definition of Done (ТЗ 15.3)

Этап считается завершённым, когда:

1. `mvn -B verify`, `pytest`, `npm run test:run`, `npm run build` — зелёные;
2. есть демонстрационный сценарий этапа (см. `docs/DEMO.md`);
3. каждое принятое решение записано в `docs/DECISIONS.md`;
4. новые эндпоинты отражены в `docs/API.md` и доступны в Swagger (профиль `dev`).
