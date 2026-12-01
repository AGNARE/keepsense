package com.keepsense.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import com.keepsense.support.TestData;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Сквозной сценарий S1 (ТЗ 1.5.1, 10.8): высокий риск → очередь HR → рекомендация → действие → согласование →
 * сотрудник уходит из «Требуют решения».
 *
 * <p>Почему пороги риска меняются на время теста: уровень HIGH не должен зависеть от доступности ML-сервиса и от
 * формулы конкретной модели. Понижая пороги (1/2), тест проверяет поток, а не арифметику риска; исходные значения
 * восстанавливаются в {@code finally}. Уровень HIGH подтверждается ответом API до начала сценария.
 */
class S1FlowIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("S1: HIGH → очередь → рекомендация → действие → согласование → очередь очищается")
    void highRiskEmployeeGoesThroughActionFlow_S1() {
        ApiClient hr = hrClient();
        ApiClient owner = ownerClient();

        JsonNode riskSettings = hr.get("/api/v1/settings").json().path("risk");
        int lowThreshold = riskSettings.path("lowThreshold").asInt();
        int highThreshold = riskSettings.path("highThreshold").asInt();
        try {
            updateSetting(hr, "risk.lowThreshold", 1);
            updateSetting(hr, "risk.highThreshold", 2);

            String email = "s1-flow-" + UUID.randomUUID().toString().substring(0, 8) + "@keepsense.test";
            TestData.EmployeeActivity data =
                    TestData.seedEmployeeWithActivity(this, hr, email, "Сценарий Первый");

            // 1. Сотрудник действительно в зоне HIGH.
            var recalculated = hr.post("/api/v1/risk/" + data.employeeId() + "/recalculate", null);
            assertThat(recalculated.status()).isEqualTo(200);
            assertThat(recalculated.json().path("level").asText()).isEqualTo("HIGH");

            // 2. Он в блоке HR «Требуют решения», и счётчик меню это подтверждает.
            JsonNode queue = hr.get("/api/v1/home/queue").json();
            assertThat(queueHasEmployee(queue, "to-decide", data.employeeId())).isTrue();
            long toDecideBefore = queueCounts(hr).path("toDecide").asLong();
            assertThat(toDecideBefore).isGreaterThanOrEqualTo(1);

            // 3. Рекомендация «риск × эффективность» доступна и содержит сегмент.
            var recommendation = hr.get("/api/v1/employees/" + data.employeeId() + "/recommendation");
            assertThat(recommendation.status()).isEqualTo(200);
            String segment = recommendation.json().path("segment").asText();
            assertThat(segment).isNotBlank();
            assertThat(recommendation.json().path("title").asText()).isNotBlank();

            // 4. Действие создаётся из рекомендации: поощрение или мера удержания.
            boolean bonus = List.of("RETAIN_PRIORITY", "REWARD").contains(segment);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("employeeId", data.employeeId().toString());
            body.put("title", "Действие по рекомендации");
            body.put(
                    "description",
                    "Основание: рекомендация «" + segment + "» при высоком уровне внимания и рассчитанном KPI");
            body.put("dueDate", LocalDate.now().plusDays(14).toString());
            String rewardLevel = recommendation.json().path("rewardLevel").asText(null);
            if (bonus) {
                body.put("type", "BONUS");
                body.put("rewardLevel", rewardLevel == null ? "S" : rewardLevel);
            } else {
                body.put("type", "RETENTION_MEASURE");
                body.put("measureTypeCode", "WORKLOAD_REVIEW");
            }
            var created = hr.post("/api/v1/actions", body);
            assertThat(created.status()).isEqualTo(201);
            UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());
            String status = created.json().path("action").path("status").asText();
            assertThat(status).isIn("PROPOSED", "APPROVED");

            // 5. При необходимости — согласование (BR-ACT-3/5: премию HR утверждает владелец).
            if ("PROPOSED".equals(status)) {
                ensureBudget(owner);
                var approved = owner.post(
                        "/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Согласовано владельцем"));
                assertThat(approved.status()).isEqualTo(200);
            }
            var card = hr.get("/api/v1/actions/" + actionId);
            assertThat(card.status()).isEqualTo(200);
            assertThat(card.json().path("action").path("status").asText()).isEqualTo("APPROVED");
            assertThat(card.json().path("events").size()).isGreaterThanOrEqualTo(1);

            // 6. После действия сотрудник исчезает из «Требуют решения», счётчик уменьшается.
            JsonNode queueAfter = hr.get("/api/v1/home/queue").json();
            assertThat(queueHasEmployee(queueAfter, "to-decide", data.employeeId())).isFalse();
            assertThat(toDecideAfter(hr, toDecideBefore)).isLessThan(toDecideBefore);
        } finally {
            updateSetting(hr, "risk.lowThreshold", lowThreshold);
            updateSetting(hr, "risk.highThreshold", highThreshold);
        }
    }

    // ------------------------------------------------------------------ помощники

    private void updateSetting(ApiClient client, String key, int value) {
        var response = client.put("/api/v1/settings/" + key, Map.of("value", value));
        assertThat(response.status())
                .withFailMessage("Не удалось изменить настройку %s: %s %s", key, response.status(), response.body())
                .isEqualTo(200);
    }

    private JsonNode queueCounts(ApiClient client) {
        var me = client.get("/api/v1/me");
        assertThat(me.status()).isEqualTo(200);
        return me.json().path("queueCounts");
    }

    /** Счётчик может измениться и от фонового пересчёта риска, поэтому ждём уменьшения, а не одного запроса. */
    private long toDecideAfter(ApiClient client, long before) {
        long last = before;
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            last = queueCounts(client).path("toDecide").asLong();
            if (last < before) {
                return last;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return last;
    }

    private boolean queueHasEmployee(JsonNode queue, String blockId, UUID employeeId) {
        for (JsonNode block : queue.path("blocks")) {
            if (!blockId.equals(block.path("id").asText())) {
                continue;
            }
            for (JsonNode item : block.path("items")) {
                if (item.path("to").asText().contains(employeeId.toString())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Бюджет нужен для утверждения премии (FR-BUD-3): создаём его, если на сегодня покрытия нет. */
    private void ensureBudget(ApiClient owner) {
        LocalDate today = LocalDate.now();
        var budgets = owner.get("/api/v1/budgets");
        assertThat(budgets.status()).isEqualTo(200);
        for (JsonNode budget : budgets.json()) {
            boolean organizationWide = budget.path("departmentId").isMissingNode()
                    || budget.path("departmentId").isNull();
            LocalDate start = LocalDate.parse(budget.path("periodStart").asText());
            LocalDate end = LocalDate.parse(budget.path("periodEnd").asText());
            if (organizationWide && !today.isBefore(start) && !today.isAfter(end)) {
                return;
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("periodStart", today.toString());
        body.put("periodEnd", today.plusMonths(2).toString());
        body.put("amount", new BigDecimal("5000000"));
        body.put("currency", "KGS");
        var created = owner.post("/api/v1/budgets", body);
        assertThat(created.status())
                .withFailMessage("Бюджет не создан: %s %s", created.status(), created.body())
                .isEqualTo(201);
    }
}
