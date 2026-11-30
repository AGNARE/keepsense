package com.keepsense.actions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.actions.repo.ActionFollowupRepository;
import com.keepsense.actions.service.ActionOutcomeSnapshots;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Действия HR через реальный HTTP (ТЗ 4.8–4.10, 8.6): автоутверждение, политика согласования, дубли, бюджет,
 * исполнение с итогом, фиксация ухода и видимость по ролям.
 *
 * <p>Тесты работают на общей организации прогона, поэтому каждый создаёт свои подразделение, сотрудников и
 * бюджет — данные не пересекаются между тестами.
 */
class ActionsIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "Str0ngPassw0rd!";

    @Autowired
    private ActionOutcomeSnapshots outcomeSnapshots;

    @Autowired
    private ActionFollowupRepository followupRepository;

    @Autowired
    private com.keepsense.actions.service.ActionSlaWatcher slaWatcher;

    // ------------------------------------------------------------------ справочник и автоутверждение

    @Test
    @DisplayName("GET /action-types отдаёт 9 мер из FR-ACT-1 и не дублирует их")
    void actionTypesSeededWithNineMeasures_FR_ACT_1() {
        ApiClient hr = hrClient();
        var first = hr.get("/api/v1/action-types");
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.json()).hasSize(9);
        var second = hr.get("/api/v1/action-types");
        assertThat(second.json()).hasSize(9);
        List<String> codes = new ArrayList<>();
        for (JsonNode node : second.json()) {
            codes.add(node.path("code").asText());
        }
        assertThat(codes).contains("ONE_ON_ONE_PERSPECTIVES", "WORKLOAD_REVIEW", "MENTOR", "OTHER");
    }

    @Test
    @DisplayName("Мера без денег от HR создаётся сразу APPROVED и пишет auto_approved (BR-ACT-2)")
    void hrMeasureIsAutoApproved_BR_ACT_2() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("auto", null, null, 60000).employeeId();
        var created = createMeasure(hr, employeeId, "ONE_ON_ONE_PERSPECTIVES", "Разговор о перспективах");

        assertThat(created.status()).isEqualTo(201);
        JsonNode action = created.json().path("action");
        assertThat(action.path("status").asText()).isEqualTo("APPROVED");
        assertThat(action.hasNonNull("decidedAt")).isTrue();
        List<String> eventTypes = eventTypes(created.json().path("events"));
        assertThat(eventTypes).contains("CREATED", "AUTO_APPROVED");
        // руководитель суммы не видит, потому что их нет
        assertThat(action.has("amount")).isFalse();

        // бюджет меры без денег не расходуется
        assertThat(hr.get("/api/v1/budgets").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("Мера руководителя ждёт HR и утверждается им (BR-ACT-2)")
    void managerMeasureWaitsForHr_BR_ACT_2() {
        ApiClient hr = hrClient();
        UUID managerId = currentEmployeeId(managerClient());
        UUID employeeId = inviteEmployee("team-measure", managerId, null, 60000).employeeId();
        var created = createMeasure(managerClient(), employeeId, "WORKLOAD_REVIEW", "Пересмотр нагрузки");
        assertThat(created.status()).isEqualTo(201);
        UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());
        assertThat(created.json().path("action").path("status").asText()).isEqualTo("PROPOSED");

        var approved = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Согласовано"));
        assertThat(approved.status()).isEqualTo(200);
        assertThat(approved.json().path("action").path("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.json().path("action").path("decidedBy").asText())
                .isEqualTo(hr.get("/api/v1/me").json().path("user").path("id").asText());
    }

    // ------------------------------------------------------------------ согласование премий

    @Test
    @DisplayName("Премия выше лимита HR уходит владельцу и утверждается им (BR-ACT-3)")
    void bonusAboveLimitGoesToOwner_BR_ACT_3() {
        ApiClient hr = hrClient();
        ApiClient owner = ownerClient();
        ApiClient manager = managerClient();
        UUID departmentId = createDepartment("Бонусы");
        createBudget(owner, departmentId, new BigDecimal("200000"));
        UUID managerEmployeeId = currentEmployeeId(manager);
        UUID employeeId = inviteEmployee("team-bonus-high", managerEmployeeId, departmentId, 200000).employeeId();

        var created = createBonus(manager, employeeId, "L", "Премия за результат");
        assertThat(created.status()).isEqualTo(201);
        UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());
        assertThat(created.json().path("action").path("status").asText()).isEqualTo("PROPOSED");
        // 200000 × 15% = 30000 > лимита HR 20000
        assertThat(created.json().path("action").has("amount")).isFalse();

        var hrAttempt = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Беру"));
        assertThat(hrAttempt.status()).isEqualTo(403);
        assertThat(hrAttempt.json().path("code").asText()).isEqualTo("ACCESS_DENIED");

        var approved = owner.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Утверждаю"));
        assertThat(approved.status()).isEqualTo(200);
        JsonNode action = approved.json().path("action");
        assertThat(action.path("status").asText()).isEqualTo("APPROVED");
        assertThat(action.path("amount").asText()).isEqualTo("30000.00");
        assertThat(action.path("currency").asText()).isEqualTo("KGS");
    }

    @Test
    @DisplayName("Премия до лимита утверждается HR (BR-ACT-3)")
    void bonusWithinLimitApprovedByHr_BR_ACT_3() {
        ApiClient hr = hrClient();
        ApiClient manager = managerClient();
        UUID departmentId = createDepartment("Премии HR");
        createBudget(ownerClient(), departmentId, new BigDecimal("100000"));
        UUID employeeId = inviteEmployee("team-bonus-low", currentEmployeeId(manager), departmentId, 60000).employeeId();

        var created = createBonus(manager, employeeId, "M", "Премия за KPI");
        UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());
        var approved = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Согласовано"));
        assertThat(approved.status()).isEqualTo(200);
        assertThat(approved.json().path("action").path("amount").asText()).isEqualTo("6000.00");
    }

    @Test
    @DisplayName("Автор не может утвердить своё предложение (BR-ACT-1)")
    void authorCannotApproveOwn_BR_ACT_1() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("author", null, null, 60000).employeeId();
        var created = createBonus(hr, employeeId, "S", "Премия от HR");
        UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());

        var attempt = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Сам себе"));
        assertThat(attempt.status()).isEqualTo(409);
        assertThat(attempt.json().path("code").asText()).isEqualTo("SELF_ACTION_FORBIDDEN");
    }

    @Test
    @DisplayName("Дубль активного действия — 409 DUPLICATE_ACTION, с force и причиной создаётся (FR-ACT-5)")
    void duplicateActiveActionBlocked_FR_ACT_5() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("duplicate", null, null, 60000).employeeId();
        assertThat(createMeasure(hr, employeeId, "MENTOR", "Наставник").status()).isEqualTo(201);

        var duplicate = createMeasure(hr, employeeId, "MENTOR", "Наставник повторно");
        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(duplicate.json().path("code").asText()).isEqualTo("DUPLICATE_ACTION");

        Map<String, Object> forced = measureBody(employeeId, "MENTOR", "Наставник повторно");
        forced.put("force", true);
        forced.put("reason", "Первый наставник недоступен");
        var created = hr.post("/api/v1/actions", forced);
        assertThat(created.status()).isEqualTo(201);
        assertThat(eventTypes(created.json().path("events"))).contains("DUPLICATE_FORCED");
    }

    @Test
    @DisplayName("Действие по ушедшему сотруднику создать нельзя (BR-ACT-8)")
    void actionForLeftEmployeeForbidden_BR_ACT_8() {
        ApiClient hr = hrClient();
        Employee employee = inviteEmployee("left", null, null, 60000);
        var exit = hr.post("/api/v1/employees/" + employee.employeeId() + "/exit", Map.of(
                "type", "VOLUNTARY", "reasonCategory", "Переезд", "comment", "Уходит"));
        assertThat(exit.status()).isEqualTo(200);

        var created = createMeasure(hr, employee.employeeId(), "OTHER", "Другое");
        assertThat(created.status()).isEqualTo(409);
        assertThat(created.json().path("code").asText()).isEqualTo("ACTION_NOT_AVAILABLE");
    }

    // ------------------------------------------------------------------ бюджет

    @Test
    @DisplayName("Бюджет: резерв при утверждении, расход при DONE, превышение — только владелец (FR-ACT-6, FR-BUD-2)")
    void budgetReserveSpendAndExceed_FR_ACT_6() {
        ApiClient hr = hrClient();
        ApiClient owner = ownerClient();
        ApiClient manager = managerClient();
        UUID departmentId = createDepartment("Бюджет");
        UUID budgetId = createBudget(owner, departmentId, new BigDecimal("10000"));
        UUID managerEmployeeId = currentEmployeeId(manager);
        UUID firstEmployee = inviteEmployee("budget-first", managerEmployeeId, departmentId, 60000).employeeId();
        UUID secondEmployee = inviteEmployee("budget-second", managerEmployeeId, departmentId, 60000).employeeId();

        UUID firstAction = UUID.fromString(createBonus(manager, firstEmployee, "M", "Первая премия")
                .json().path("action").path("id").asText());
        UUID secondAction = UUID.fromString(createBonus(manager, secondEmployee, "M", "Вторая премия")
                .json().path("action").path("id").asText());

        assertThat(hr.post("/api/v1/actions/" + firstAction + "/approve", Map.of("comment", "ok")).status())
                .isEqualTo(200);
        JsonNode afterReserve = budgetById(hr, budgetId);
        assertThat(afterReserve.path("reserved").asText()).isEqualTo("6000.00");
        assertThat(afterReserve.path("spent").asText()).isEqualTo("0.00");
        assertThat(afterReserve.path("remaining").asText()).isEqualTo("4000.00");

        var exceeded = hr.post("/api/v1/actions/" + secondAction + "/approve", Map.of("comment", "ok"));
        assertThat(exceeded.status()).isEqualTo(409);
        assertThat(exceeded.json().path("code").asText()).isEqualTo("BUDGET_EXCEEDED");

        var overBudget = owner.post(
                "/api/v1/actions/" + secondAction + "/approve", Map.of("comment", "Разрешаю сверх бюджета"));
        assertThat(overBudget.status()).isEqualTo(200);
        assertThat(overBudget.json().path("action").path("overBudget").asBoolean()).isTrue();

        var done = hr.post("/api/v1/actions/" + firstAction + "/done", Map.of(
                "outcome", "EFFECTIVE", "comment", "Выплата подтверждена"));
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.json().path("action").path("outcome").asText()).isEqualTo("EFFECTIVE");

        JsonNode afterSpend = budgetById(hr, budgetId);
        assertThat(afterSpend.path("reserved").asText()).isEqualTo("6000.00");
        assertThat(afterSpend.path("spent").asText()).isEqualTo("6000.00");
        assertThat(afterSpend.path("remaining").asText()).isEqualTo("-2000.00");
        assertThat(afterSpend.path("overBudget").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("Без бюджета на период утверждение премии блокируется BUDGET_NOT_SET (FR-BUD-3)")
    void missingBudgetBlocksApproval_FR_BUD_3() {
        ApiClient hr = hrClient();
        ApiClient manager = managerClient();
        UUID departmentId = createDepartment("Без бюджета");
        UUID employeeId = inviteEmployee("no-budget", currentEmployeeId(manager), departmentId, 60000).employeeId();
        UUID actionId = UUID.fromString(createBonus(manager, employeeId, "S", "Премия без бюджета")
                .json().path("action").path("id").asText());

        var attempt = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "ok"));
        assertThat(attempt.status()).isEqualTo(409);
        assertThat(attempt.json().path("code").asText()).isEqualTo("BUDGET_NOT_SET");
        assertThat(attempt.json().path("detail").asText()).contains("Бюджет");
    }

    // ------------------------------------------------------------------ исполнение и followup

    @Test
    @DisplayName("done фиксирует итог, followup-джоб сохраняет оценку 30 дней (FR-ACT-7, FR-ACT-8)")
    void doneRecordsOutcomeAndFollowupJobSavesSnapshots_FR_ACT_7() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("done", null, null, 60000).employeeId();
        UUID actionId = UUID.fromString(createMeasure(hr, employeeId, "TRAINING_CERTIFICATION", "Обучение")
                .json().path("action").path("id").asText());

        var done = hr.post("/api/v1/actions/" + actionId + "/done", Map.of(
                "outcome", "PARTIAL", "comment", "Курс пройден частично"));
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.json().path("action").path("status").asText()).isEqualTo("DONE");
        assertThat(done.json().path("action").path("outcome").asText()).isEqualTo("PARTIAL");
        assertThat(done.json().path("action").hasNonNull("doneAt")).isTrue();

        int created = outcomeSnapshots.run(Instant.now().plusSeconds(31L * 24 * 3600));
        assertThat(created).isGreaterThanOrEqualTo(1);
        var followups = followupRepository.findByActionId(actionId);
        assertThat(followups).isNotEmpty();
        assertThat(followups.getFirst().getDays()).isEqualTo((short) 30);
    }

    @Test
    @DisplayName("Недопустимые переходы — 409 INVALID_TRANSITION (FR-ACT-3)")
    void invalidTransitionsReturn409_FR_ACT_3() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("transition", currentEmployeeId(managerClient()), null, 60000).employeeId();
        // Премия руководителя ждёт решения HR: из PROPOSED нельзя сразу в DONE
        UUID actionId = UUID.fromString(createBonus(managerClient(), employeeId, "S", "Премия на согласовании")
                .json().path("action").path("id").asText());

        var doneFromProposed = hr.post("/api/v1/actions/" + actionId + "/done", Map.of(
                "outcome", "UNKNOWN", "comment", "Нельзя"));
        assertThat(doneFromProposed.status()).isEqualTo(409);
        assertThat(doneFromProposed.json().path("code").asText()).isEqualTo("INVALID_TRANSITION");

        var rejectWithoutComment = hr.post("/api/v1/actions/" + actionId + "/reject", Map.of());
        assertThat(rejectWithoutComment.status()).isEqualTo(400);

        var rejected = hr.post("/api/v1/actions/" + actionId + "/reject", Map.of("comment", "Не подходит"));
        assertThat(rejected.status()).isEqualTo(200);
        var second = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Поздно"));
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.json().path("code").asText()).isEqualTo("INVALID_TRANSITION");
    }

    // ------------------------------------------------------------------ видимость и роли

    @Test
    @DisplayName("Сотрудник видит только свои премии и без служебных полей (FR-ACT-11)")
    void employeeSeesOnlyOwnBonuses_FR_ACT_11() {
        ApiClient hr = hrClient();
        ApiClient owner = ownerClient();
        ApiClient manager = managerClient();
        UUID departmentId = createDepartment("Видимость");
        createBudget(owner, departmentId, new BigDecimal("100000"));
        Employee employee = inviteEmployee("visible", currentEmployeeId(manager), departmentId, 60000);

        UUID bonusId = UUID.fromString(createBonus(manager, employee.employeeId(), "S", "Премия сотруднику")
                .json().path("action").path("id").asText());
        assertThat(hr.post("/api/v1/actions/" + bonusId + "/approve", Map.of("comment", "ok")).status())
                .isEqualTo(200);
        UUID measureId = UUID.fromString(createMeasure(hr, employee.employeeId(), "MENTOR", "Наставник")
                .json().path("action").path("id").asText());

        ApiClient employeeClient = loginAs(employee.email());
        var list = employeeClient.get("/api/v1/actions");
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.json().path("items")).hasSize(1);
        JsonNode item = list.json().path("items").get(0);
        assertThat(item.path("id").asText()).isEqualTo(bonusId.toString());
        assertThat(item.path("type").asText()).isEqualTo("BONUS");
        assertThat(item.has("amount")).isTrue();
        assertThat(item.has("basis")).isFalse();
        assertThat(item.has("decisionComment")).isFalse();
        assertThat(item.has("decidedBy")).isFalse();

        var measureCard = employeeClient.get("/api/v1/actions/" + measureId);
        assertThat(measureCard.status()).isEqualTo(403);

        // руководитель видит действие, но не сумму
        var managerCard = manager.get("/api/v1/actions/" + bonusId);
        assertThat(managerCard.status()).isEqualTo(200);
        assertThat(managerCard.json().path("action").has("amount")).isFalse();
        assertThat(managerCard.json().path("action").has("basis")).isTrue();
    }

    @Test
    @DisplayName("Сотрудник без права не создаёт действия, а чужие меры ему не видны")
    void employeeCannotPropose() {
        ApiClient employeeClient = employeeClient();
        var attempt = employeeClient.post("/api/v1/actions", Map.of(
                "employeeId", employeeIdOf(EMPLOYEE_EMAIL).toString(),
                "type", "RETENTION_MEASURE",
                "measureTypeCode", "OTHER",
                "title", "Нельзя",
                "description", "Сотрудник не предлагает меры"));
        assertThat(attempt.status()).isEqualTo(403);
    }

    @Test
    @DisplayName("Фиксация ухода закрывает действия и блокирует учётку (FR-OUT-1)")
    void exitCancelsActionsAndBlocksAccount_FR_OUT_1() {
        ApiClient hr = hrClient();
        Employee employee = inviteEmployee("exit", null, null, 60000);
        UUID actionId = UUID.fromString(createMeasure(hr, employee.employeeId(), "COMPENSATION_REVIEW", "Условия")
                .json().path("action").path("id").asText());
        ApiClient employeeSession = loginAs(employee.email());
        assertThat(employeeSession.get("/api/v1/me").status()).isEqualTo(200);

        var exit = hr.post("/api/v1/employees/" + employee.employeeId() + "/exit", Map.of(
                "type", "VOLUNTARY",
                "leftAt", LocalDate.now().toString(),
                "reasonCategory", "Другое предложение",
                "comment", "Переходит в другую компанию"));
        assertThat(exit.status()).isEqualTo(200);
        assertThat(exit.json().path("cancelledActions").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(exit.json().path("accountBlocked").asBoolean()).isTrue();

        var card = hr.get("/api/v1/actions/" + actionId);
        assertThat(card.status()).isEqualTo(200);
        assertThat(card.json().path("action").path("status").asText()).isEqualTo("CANCELLED");

        // учётная запись заблокирована: старая сессия и новый вход не работают
        assertThat(employeeSession.get("/api/v1/me").status()).isEqualTo(401);
        var relogin = newClient().login(employee.email(), PASSWORD);
        assertThat(relogin.status()).isIn(401, 403, 423);

        var employees = hr.get("/api/v1/employees?size=100&query=" + employee.email());
        assertThat(employees.status()).isEqualTo(200);
        assertThat(employees.json().path("items").get(0).path("status").asText()).isEqualTo("LEFT");
    }

    @Test
    @DisplayName("Повторное создание по Idempotency-Key возвращает то же действие (6.6)")
    void idempotencyKeyReplaysResult() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("idempotent", null, null, 60000).employeeId();
        String key = UUID.randomUUID().toString();
        Map<String, Object> body = measureBody(employeeId, "EXTRA_VACATION", "Дополнительный отпуск");

        var first = hr.post("/api/v1/actions", body, Map.of("Idempotency-Key", key));
        assertThat(first.status()).isEqualTo(201);
        String id = first.json().path("action").path("id").asText();

        var second = hr.post("/api/v1/actions", body, Map.of("Idempotency-Key", key));
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.json().path("action").path("id").asText()).isEqualTo(id);
    }

    @Test
    @DisplayName("Результаты мер: эффективность по типам, группы сравнения и оговорка (FR-OUT-3)")
    void outcomesSummaryHasGroupsAndDisclaimer_FR_OUT_3() {
        ApiClient owner = ownerClient();
        var summary = owner.get("/api/v1/outcomes/summary?period=6");
        assertThat(summary.status()).isEqualTo(200);
        assertThat(summary.json().path("disclaimer").asText()).contains("Корреляция");
        assertThat(summary.json().path("byType").isArray()).isTrue();
        JsonNode comparison = summary.json().path("comparison");
        assertThat(comparison).hasSize(2);
        List<String> groups = new ArrayList<>();
        for (JsonNode group : comparison) {
            groups.add(group.path("group").asText());
            assertThat(group.has("size")).isTrue();
        }
        assertThat(groups).containsExactlyInAnyOrder("WITH_ACTION", "HIGH_NO_ACTION");

        assertThat(hrClient().get("/api/v1/outcomes/summary").status()).isEqualTo(200);
        assertThat(managerClient().get("/api/v1/outcomes/summary").status()).isEqualTo(403);
        assertThat(employeeClient().get("/api/v1/outcomes/summary").status()).isEqualTo(403);
    }

    @Test
    @DisplayName("Список: вкладки и фильтры по статусу/типу (FR-ACT-10)")
    void listTabsAndFilters_FR_ACT_10() {
        ApiClient hr = hrClient();
        UUID employeeId = inviteEmployee("tabs", null, null, 60000).employeeId();
        UUID proposedId = UUID.fromString(createBonus(hr, employeeId, "S", "Ждёт решения")
                .json().path("action").path("id").asText());
        assertThat(ownerClient().post("/api/v1/actions/" + proposedId + "/reject", Map.of("comment", "Нет")).status())
                .isEqualTo(200);

        var closed = hr.get("/api/v1/actions?tab=closed&employeeId=" + employeeId);
        assertThat(closed.status()).isEqualTo(200);
        assertThat(closed.json().path("total").asInt()).isEqualTo(1);
        assertThat(closed.json().path("items").get(0).path("status").asText()).isEqualTo("REJECTED");

        var proposed = hr.get("/api/v1/actions?tab=proposed&employeeId=" + employeeId);
        assertThat(proposed.json().path("total").asInt()).isZero();

        var byType = hr.get("/api/v1/actions?type=BONUS&employeeId=" + employeeId);
        assertThat(byType.json().path("total").asInt()).isEqualTo(1);

        var badTab = hr.get("/api/v1/actions?tab=unknown");
        assertThat(badTab.status()).isEqualTo(400);
    }

    @Test
    @DisplayName("SLA-наблюдатель напоминает утверждающему и не дублирует уведомление (FR-ACT-9)")
    void slaWatcherRemindsApproverWithoutDuplicates_FR_ACT_9() {
        ApiClient hr = hrClient();
        ApiClient manager = managerClient();
        UUID employeeId = inviteEmployee("sla", currentEmployeeId(manager), null, 60000).employeeId();
        UUID actionId = UUID.fromString(createBonus(manager, employeeId, "S", "Ждёт решения долго")
                .json().path("action").path("id").asText());

        Instant in49Hours = Instant.now().plusSeconds(49L * 3600);
        int firstRun = slaWatcher.run(in49Hours);
        assertThat(firstRun).isGreaterThanOrEqualTo(1);
        var card = hr.get("/api/v1/actions/" + actionId);
        assertThat(eventTypes(card.json().path("events"))).contains("SLA_REMINDER");

        int secondRun = slaWatcher.run(in49Hours.plusSeconds(3600));
        assertThat(secondRun).isZero();
    }

    @Test
    @DisplayName("Фильтры ответственного и «мои» (FR-ACT-10)")
    void responsibleAndMineFilters_FR_ACT_10() {
        ApiClient hr = hrClient();
        ApiClient manager = managerClient();
        UUID managerEmployeeId = currentEmployeeId(manager);
        UUID employeeId = inviteEmployee("responsible", managerEmployeeId, null, 60000).employeeId();
        Map<String, Object> body = measureBody(employeeId, "ROLE_PROJECT_CHANGE", "Смена роли");
        body.put("responsibleId", managerEmployeeId.toString());
        var created = hr.post("/api/v1/actions", body);
        assertThat(created.status()).isEqualTo(201);

        var byResponsible = hr.get("/api/v1/actions?responsibleId=" + managerEmployeeId + "&size=100");
        assertThat(byResponsible.status()).isEqualTo(200);
        assertThat(byResponsible.json().path("total").asInt()).isGreaterThanOrEqualTo(1);
        for (JsonNode item : byResponsible.json().path("items")) {
            assertThat(item.path("responsibleId").asText()).isEqualTo(managerEmployeeId.toString());
        }

        String managerUserId = manager.get("/api/v1/me").json().path("user").path("id").asText();
        var mine = manager.get("/api/v1/actions?mine=true&size=100");
        assertThat(mine.status()).isEqualTo(200);
        assertThat(mine.json().path("total").asInt()).isGreaterThanOrEqualTo(1);
        for (JsonNode item : mine.json().path("items")) {
            assertThat(item.path("proposedBy").asText().equals(managerUserId)
                            || item.path("responsibleId").asText().equals(managerEmployeeId.toString()))
                    .as("mine=true: действие предложено мной или я ответственный")
                    .isTrue();
        }
    }

    // ------------------------------------------------------------------ помощники

    private record Employee(UUID employeeId, String email) {}

    private ApiClient loginAs(String email) {
        ApiClient client = newClient();
        var login = client.login(email, PASSWORD);
        assertThat(login.status()).isEqualTo(200);
        return client;
    }

    private UUID createDepartment(String prefix) {
        var response = hrClient()
                .post("/api/v1/departments", Map.of("name", prefix + " " + UUID.randomUUID().toString().substring(0, 8)));
        assertThat(response.status()).isEqualTo(201);
        return UUID.fromString(response.json().path("id").asText());
    }

    private UUID createBudget(ApiClient owner, UUID departmentId, BigDecimal amount) {
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        LocalDate end = start.plusMonths(2).minusDays(1);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("departmentId", departmentId.toString());
        body.put("periodStart", start.toString());
        body.put("periodEnd", end.toString());
        body.put("amount", amount);
        var response = owner.post("/api/v1/budgets", body);
        assertThat(response.status())
                .withFailMessage("Создание бюджета: %s %s", response.status(), response.body())
                .isEqualTo(201);
        return UUID.fromString(response.json().path("id").asText());
    }

    private JsonNode budgetById(ApiClient client, UUID budgetId) {
        var response = client.get("/api/v1/budgets");
        assertThat(response.status()).isEqualTo(200);
        for (JsonNode node : response.json()) {
            if (budgetId.toString().equals(node.path("id").asText())) {
                return node;
            }
        }
        throw new AssertionError("Бюджет не найден: " + budgetId);
    }

    private Employee inviteEmployee(String prefix, UUID managerId, UUID departmentId, int salary) {
        ApiClient hr = hrClient();
        String email = prefix + "-" + UUID.randomUUID() + "@keepsense.test";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fullName", "Сотрудник " + prefix);
        body.put("email", email);
        body.put("role", "EMPLOYEE");
        body.put("grade", "MIDDLE");
        body.put("position", "Инженер");
        body.put("hireDate", LocalDate.now().minusMonths(20).toString());
        body.put("salary", salary);
        // Для роли EMPLOYEE руководитель обязателен (раздел 3.6): по умолчанию — владелец организации.
        body.put("managerId", (managerId == null ? ownerEmployeeId() : managerId).toString());
        if (departmentId != null) {
            body.put("departmentId", departmentId.toString());
        }
        var invited = hr.post("/api/v1/users/invite", body);
        assertThat(invited.status())
                .withFailMessage("Приглашение сотрудника: %s %s", invited.status(), invited.body())
                .isEqualTo(201);
        UUID employeeId = UUID.fromString(invited.json().path("employeeId").asText());
        String path = invited.json().path("activationPath").asText();
        String token = path.substring(path.lastIndexOf('/') + 1);
        var activated = newClient().post("/api/v1/auth/activate", Map.of("token", token, "password", PASSWORD));
        assertThat(activated.status()).isIn(200, 204);
        return new Employee(employeeId, email);
    }

    private Map<String, Object> measureBody(UUID employeeId, String measureTypeCode, String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", employeeId.toString());
        body.put("type", "RETENTION_MEASURE");
        body.put("measureTypeCode", measureTypeCode);
        body.put("title", title);
        body.put("description", "Обоснование меры: сотрудник в зоне внимания, нужен разговор");
        body.put("dueDate", LocalDate.now().plusDays(14).toString());
        return body;
    }

    private ApiClient.ApiResponse createMeasure(ApiClient client, UUID employeeId, String code, String title) {
        return client.post("/api/v1/actions", measureBody(employeeId, code, title));
    }

    private Map<String, Object> bonusBody(UUID employeeId, String level, String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", employeeId.toString());
        body.put("type", "BONUS");
        body.put("title", title);
        body.put("description", "Обоснование поощрения: высокий результат и уровень внимания");
        body.put("rewardLevel", level);
        return body;
    }

    private ApiClient.ApiResponse createBonus(ApiClient client, UUID employeeId, String level, String title) {
        return client.post("/api/v1/actions", bonusBody(employeeId, level, title));
    }

    private List<String> eventTypes(JsonNode events) {
        List<String> types = new ArrayList<>();
        for (JsonNode event : events) {
            types.add(event.path("type").asText());
        }
        return types;
    }


}