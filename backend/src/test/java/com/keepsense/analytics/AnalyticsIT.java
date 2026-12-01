package com.keepsense.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Моя очередь», счётчики {@code /me}, клиентские события, метрики и журнал (ТЗ 4.13, 4.15, 8.7, 10.5).
 */
class AnalyticsIT extends AbstractIntegrationTest {

    /** Соответствие блока очереди и ключа счётчика (FR-HOME-2). */
    private static final Map<String, String> BLOCK_KEYS = Map.of(
            "to-decide", "toDecide",
            "to-approve", "toApprove",
            "overdue", "overdue",
            "data-and-surveys", "pulse",
            "team-attention", "teamAttention",
            "my-proposals", "toApprove",
            "one-on-ones-week", "oneOnOnes",
            "rating-needed", "rating",
            "my-tasks", "myTasks");

    private static final List<String> COUNT_KEYS =
            List.of("toDecide", "toApprove", "overdue", "myTasks", "pulse", "oneOnOnes", "rating", "teamAttention");

    @Test
    @DisplayName("Очередь HR содержит ожидаемые блоки (ТЗ 10.5, FR-HOME-1)")
    void hrQueueBlocks() {
        JsonNode queue = queue(hrClient(), "HR");
        assertBlockIds(queue, "to-decide", "to-approve", "overdue", "data-and-surveys");
    }

    @Test
    @DisplayName("Очередь руководителя содержит ожидаемые блоки (ТЗ 10.5)")
    void managerQueueBlocks() {
        JsonNode queue = queue(managerClient(), "MANAGER");
        assertBlockIds(queue, "team-attention", "my-proposals", "one-on-ones-week", "rating-needed", "my-tasks");
    }

    @Test
    @DisplayName("Очередь владельца содержит ожидаемые блоки (ТЗ 10.5)")
    void ownerQueueBlocks() {
        JsonNode queue = queue(ownerClient(), "OWNER");
        assertBlockIds(queue, "to-approve", "budget", "company-picture", "outcomes");
    }

    @Test
    @DisplayName("Очередь сотрудника содержит ожидаемые блоки (ТЗ 10.5)")
    void employeeQueueBlocks() {
        JsonNode queue = queue(employeeClient(), "EMPLOYEE");
        assertBlockIds(queue, "my-tasks", "pulse", "one-on-ones-week", "hours-today", "my-rewards");
    }

    @Test
    @DisplayName("Счётчики /me совпадают с размерами блоков очереди (FR-HOME-2)")
    void countersMatchBlocks_FR_HOME_2() {
        assertCountersMatch(hrClient());
        assertCountersMatch(managerClient());
        assertCountersMatch(ownerClient());
        assertCountersMatch(employeeClient());
    }

    @Test
    @DisplayName("Блок очереди — конкретные элементы со ссылками, не больше 10 (FR-HOME-1)")
    void queueItemsAreLinkableActions_FR_HOME_1() {
        for (ApiClient client : List.of(hrClient(), managerClient(), ownerClient(), employeeClient())) {
            var response = client.get("/api/v1/home/queue");
            assertThat(response.status()).isEqualTo(200);
            JsonNode blocks = response.json().path("blocks");
            assertThat(blocks.size()).isGreaterThanOrEqualTo(4);
            for (JsonNode block : blocks) {
                assertThat(block.path("id").asText()).isNotBlank();
                assertThat(block.path("title").asText()).isNotBlank();
                assertThat(block.path("allTo").asText()).startsWith("/");
                assertThat(block.path("items").isArray()).isTrue();
                assertThat(block.path("items").size()).isLessThanOrEqualTo(10);
                assertThat(block.path("count").asLong())
                        .as("count не меньше числа показанных элементов")
                        .isGreaterThanOrEqualTo(block.path("items").size());
                for (JsonNode item : block.path("items")) {
                    assertThat(item.path("title").asText()).isNotBlank();
                    assertThat(item.path("to").asText()).startsWith("/");
                    assertThat(item.path("kind").asText()).isNotBlank();
                }
            }
        }
    }

    @Test
    @DisplayName("Пакет клиентских событий и продуктовые метрики (D-101)")
    void eventsAndProductMetrics_D101() {
        ApiClient hr = hrClient();
        List<Map<String, Object>> events = new ArrayList<>();
        events.add(Map.of(
                "name", "scenario_step",
                "route", "/risk",
                "properties", Map.of("scenario", "S1", "clicks", 3)));
        events.add(Map.of(
                "name", "scenario_step",
                "route", "/risk",
                "properties", Map.of("scenario", "S1", "clicks", 5)));
        events.add(Map.of("name", "page_view", "route", "/home"));

        var accepted = hr.post("/api/v1/events", Map.of("events", events));
        assertThat(accepted.status()).isEqualTo(200);
        assertThat(accepted.json().path("accepted").asInt()).isEqualTo(3);

        var product = hr.get("/api/v1/metrics/product");
        assertThat(product.status()).isEqualTo(200);
        JsonNode metrics = product.json().path("metrics");
        assertThat(metrics.size()).isEqualTo(8);

        JsonNode dau = metric(metrics, "MET-PROD-1");
        assertThat(dau.path("value").asLong()).isGreaterThanOrEqualTo(1);

        JsonNode threeClicks = metric(metrics, "MET-PROD-8");
        assertThat(threeClicks.path("details").path("S1").asDouble()).isEqualTo(4.0);

        JsonNode coverage = metric(metrics, "MET-PROD-6");
        assertThat(coverage.path("details").path("employees").asInt()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("Событие с неизвестным именем и пакет больше 50 отклоняются (D-101)")
    void eventsValidation_D101() {
        ApiClient hr = hrClient();
        var invalid = hr.post("/api/v1/events", Map.of("events", List.of(Map.of("name", "hack_the_planet"))));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.json().path("code").asText()).isEqualTo("VALIDATION_FAILED");

        List<Map<String, Object>> many = new ArrayList<>();
        for (int index = 0; index < 51; index++) {
            many.add(Map.of("name", "page_view", "route", "/home"));
        }
        assertThat(hr.post("/api/v1/events", Map.of("events", many)).status()).isEqualTo(400);
    }

    @Test
    @DisplayName("Бизнес-метрики отдают все MET-BIZ-* и не выдумывают значения (D-101)")
    void businessMetrics_D101() {
        var response = ownerClient().get("/api/v1/metrics/business");
        assertThat(response.status()).isEqualTo(200);
        JsonNode metrics = response.json().path("metrics");
        assertThat(metrics.size()).isEqualTo(6);
        for (String id : List.of("MET-BIZ-1", "MET-BIZ-2", "MET-BIZ-3", "MET-BIZ-4", "MET-BIZ-5", "MET-BIZ-6")) {
            assertThat(metric(metrics, id)).as(id).isNotNull();
        }
        assertThat(response.json().path("from").asText()).isNotBlank();
        assertThat(response.json().path("to").asText()).isNotBlank();
    }

    @Test
    @DisplayName("Журнал аудита показывает записи после действий и фильтруется (FR-AUD-2)")
    void auditReturnsRecordsAfterActions_FR_AUD_2() {
        ApiClient hr = hrClient();
        UUID employeeId = currentEmployeeId(employeeClient());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", employeeId.toString());
        body.put("type", "RETENTION_MEASURE");
        body.put("measureTypeCode", "WORKLOAD_REVIEW");
        body.put("title", "Пересмотр нагрузки " + UUID.randomUUID().toString().substring(0, 6));
        body.put("description", "Обоснование меры: сотрудник в зоне внимания, нужен пересмотр");
        body.put("dueDate", LocalDate.now().plusDays(10).toString());
        var created = hr.post("/api/v1/actions", body);
        assertThat(created.status()).isEqualTo(201);

        var audit = hr.get("/api/v1/audit?eventType=ACTION_CREATED&size=10");
        assertThat(audit.status()).isEqualTo(200);
        assertThat(audit.json().path("total").asLong()).isGreaterThanOrEqualTo(1);
        JsonNode first = audit.json().path("items").get(0);
        assertThat(first.path("eventType").asText()).isEqualTo("ACTION_CREATED");
        assertThat(first.path("objectType").asText()).isEqualTo("action");
        assertThat(first.path("actorName").asText()).isNotBlank();

        var empty = hr.get("/api/v1/audit?from=2999-01-01T00:00:00Z");
        assertThat(empty.status()).isEqualTo(200);
        assertThat(empty.json().path("total").asLong()).isZero();
    }

    @Test
    @DisplayName("Метрики и журнал закрыты правами metrics.read / audit.read (раздел 3.2)")
    void metricsAndAuditRequirePermissions() {
        ApiClient employee = employeeClient();
        assertThat(employee.get("/api/v1/metrics/product").status()).isEqualTo(403);
        assertThat(employee.get("/api/v1/metrics/business").status()).isEqualTo(403);
        assertThat(employee.get("/api/v1/audit").status()).isEqualTo(403);
        assertThat(managerClient().get("/api/v1/audit").status()).isEqualTo(403);
        assertThat(managerClient().get("/api/v1/metrics/product").status()).isEqualTo(403);
    }

    @Test
    @DisplayName("Очередь требует входа (FR-HOME-1)")
    void queueRequiresAuthentication() {
        assertThat(newClient().get("/api/v1/home/queue").status()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ помощники

    private JsonNode queue(ApiClient client, String role) {
        var response = client.get("/api/v1/home/queue");
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("role").asText()).isEqualTo(role);
        assertThat(response.json().path("kpis").isArray()).isTrue();
        return response.json();
    }

    private void assertBlockIds(JsonNode queue, String... expected) {
        List<String> actual = new ArrayList<>();
        for (JsonNode block : queue.path("blocks")) {
            actual.add(block.path("id").asText());
        }
        assertThat(actual).containsExactly(expected);
    }

    private void assertCountersMatch(ApiClient client) {
        JsonNode queue = client.get("/api/v1/home/queue").json();
        JsonNode counts = client.get("/api/v1/me").json().path("queueCounts");
        Map<String, Long> expected = new LinkedHashMap<>();
        for (String key : COUNT_KEYS) {
            expected.put(key, 0L);
        }
        for (JsonNode block : queue.path("blocks")) {
            String key = BLOCK_KEYS.get(block.path("id").asText());
            if (key != null) {
                expected.put(key, block.path("count").asLong());
            }
        }
        for (String key : COUNT_KEYS) {
            assertThat(counts.path(key).asLong())
                    .as("счётчик %s для роли %s", key, queue.path("role").asText())
                    .isEqualTo(expected.get(key));
        }
        assertThat(counts.size()).isEqualTo(COUNT_KEYS.size());
    }

    private JsonNode metric(JsonNode metrics, String id) {
        for (JsonNode metric : metrics) {
            if (id.equals(metric.path("id").asText())) {
                return metric;
            }
        }
        return null;
    }
}
