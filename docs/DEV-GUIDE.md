# KeepSense — руководство разработчика (backend)

Документ обязателен для всех, кто добавляет код в `backend/`. Он фиксирует соглашения, которые проверяются ArchUnit-тестами
и ревью.

## 1. Запуск и проверка

```powershell
cd backend
cmd /c "mvnw.cmd -B -ntp -DskipTests compile"        # быстрая проверка компиляции
cmd /c "mvnw.cmd -B -ntp test"                        # unit-тесты
cmd /c "mvnw.cmd -B -ntp verify"                      # + интеграционные (failsafe) + jacoco
cmd /c "mvnw.cmd -B -ntp -DskipTests spring-boot:run" # запуск (профиль dev: встроенный PostgreSQL 16)
```

- Профиль `dev` поднимает **встроенный PostgreSQL 16** (`embedded-db`), внешняя БД не нужна.
- SPA раздаётся с `/app`, API — `/api/v1`. Swagger — `/swagger-ui` в профилях `dev`/`demo`.
- Локальный порт по умолчанию 8080; при занятом порте — `SERVER_PORT=8081`.
- ML-сервис: `ML_BASE_URL` (по умолчанию `http://localhost:8001`), токен `ML_INTERNAL_TOKEN`.

## 2. Структура модуля

```
com.keepsense.<module>
 ├─ <Module>Facade.java     публичный интерфейс модуля (только он виден другим модулям)
 ├─ api/                    контроллеры + DTO (records). Контроллер не содержит логики и не знает репозиториев
 ├─ service/                бизнес-логика, @Transactional
 ├─ domain/                 JPA-сущности и политики
 └─ repo/                   Spring Data JPA
```

Правила (проверяются `ArchitectureTest`):

1. Контроллер вызывает только сервисы своего модуля.
2. Между модулями — только `*Facade` и доменные события (`com.keepsense.shared.event.Events`), не чужие репозитории и сущности.
3. `shared` не зависит от доменных модулей.
4. Циклические зависимости модулей запрещены.
5. Сущности JPA не возвращаются из API — только DTO (records).

## 3. Единая политика доступа

```java
@PreAuthorize("hasAuthority('risk.read')")               // на контроллере
accessPolicy.assertCanAccessEmployee(id, Permission.RISK_READ); // в сервисе
Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RISK_READ);
```

`AccessPolicy` — интерфейс в `shared.security`, единственная реализация — `identity.service.AccessPolicyImpl`.
Роль в коде проверять запрещено: только `Permission` и `Scope` (`ALL`/`TEAM`/`SELF`).

## 4. Сущности и схема

- Доменные сущности наследуют `shared.domain.BaseEntity` (UUID `id`, `organization_id`, `created_at`,
  `updated_at`, `version`). Если у таблицы нет всех этих колонок — добавь их миграцией, а не отступай от базового класса.
- `ddl-auto: validate`: любое расхождение сущности и Flyway-схемы роняет контекст. Новая таблица → новая миграция
  `V<N>__<описание>.sql`. Применённые миграции не редактируются.
- Деньги — `BigDecimal` (`numeric(14,2)`), в JSON — строка (`"15000.00"`), см. `JacksonConfig`.
- Перечисления хранятся как `varchar` + `CHECK` и маппятся `@Enumerated(EnumType.STRING)`.
- JSON-поля (`features`, `basis`, `answers` и т.п.): `JsonNode` / `Map<String,Object>` + `@JdbcTypeCode(SqlTypes.JSON)`.

## 5. Ошибки

```java
throw ApiException.notFound("Сотрудник не найден");
throw new ApiException(ApiErrorCode.INVALID_TRANSITION, "Нельзя перевести действие из DRAFT в DONE");
throw ApiException.validation("email", "Некорректный адрес");
```

Коды — только из `shared.error.ApiErrorCode` (раздел 6.6 ТЗ). Ответ — Problem JSON с `code`, `detail` (по-русски),
`requestId`. Для 403 использовать `ACCESS_DENIED`, для конкуррентного изменения — `CONFLICT_VERSION`.

## 6. События и пересчёт риска

Публикуй события после изменения данных:

```java
events.publishEvent(new Events.TaskChanged(organizationId, Set.of(assigneeId)));
```

`RiskRecalculationTrigger` (модуль `risk`) собирает сотрудников в 5-секундное окно и запускает пересчёт.
Не вызывай пересчёт риска напрямую из других модулей.

## 7. Аудит

Любое чувствительное действие фиксируется через `AuditFacade`:

```java
auditFacade.record(orgId, actorUserId, AuditEventType.SETTINGS_CHANGED, "settings", key, Map.of("new", value));
auditFacade.recordSalaryView(orgId, actorUserId, employeeId, "risk-card");
```

## 8. Настройки организации

Не хардкодь пороги и лимиты: `SettingsFacade` (`risk`, `kpi`, `reco`, `rewards`, `actions`, `surveys`) поверх
`organization_settings`; значения по умолчанию — `application.yml` (`keepsense.*`).

## 9. Тесты

- Unit-тесты: JUnit 5 + AssertJ + Mockito; в имени теста — ID требования (`kpiIgnoresMissingRating_FR_SIG_4`).
- Интеграционные тесты: `extends AbstractIntegrationTest`, HTTP через `ApiClient`:

```java
class TasksIT extends AbstractIntegrationTest {
    @Test
    void managerCreatesTask() {
        ApiClient hr = hrClient();
        var created = hr.post("/api/v1/projects", Map.of("name", "Проект", "ownerId", employeeId));
    }
}
```

`ownerClient()` создаёт организацию (один раз на прогон) и логинится владельцем; `newClient()` — чистый клиент;
`hrClient()`/`managerClient()` — тестовые учётки, создаваемые через приглашение (см. `TestUsers`).
Интеграционные классы называют `*IT`, unit — `*Test`.

## 10. Стиль

- Русские javadoc/комментарии там, где объясняется бизнес-правило: `/** KPI за месяц (ТЗ 5.3). */`
- Lombok только `@Getter/@Setter`; DTO — records; маппинг — вручную или MapStruct.
- Никаких заглушек в критичных путях: если требование не реализовано — `throw new ApiException(...)` с явным кодом
  и запись в `docs/DECISIONS.md`.
- Публичные тексты интерфейса — по-русски, без кодов и UUID (UX-8); запрещённые формулировки — см. BR-ETH-1.
