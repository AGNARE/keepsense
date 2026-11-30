package com.keepsense.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import com.keepsense.support.TestData;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Сценарии риска (FR-RSK-1…9): пересчёт, объяснение, симулятор без сохранения, стоимость, приватность.
 * Внешний ML-сервис может быть запущен или нет — тест принимает оба источника (`ML`/`FALLBACK`), проверяя контракт,
 * а не доступность процесса.
 */
class RiskIT extends AbstractIntegrationTest {

    @Test
    void recalculatesRiskAndExplainsFactors() {
        ApiClient hr = hrClient();
        TestData.EmployeeActivity data =
                TestData.seedEmployeeWithActivity(this, hr, "risk-main@keepsense.test", "Риск Тестов");

        ApiClient.ApiResponse recalculated = hr.post("/api/v1/risk/" + data.employeeId() + "/recalculate", null);
        assertThat(recalculated.status()).isEqualTo(200);

        JsonNode body = recalculated.json();
        assertThat(body.path("level").asText()).isIn("LOW", "MEDIUM", "HIGH", "NONE");
        assertThat(body.path("source").asText()).isIn("ML", "FALLBACK");
        assertThat(body.path("algorithm").asText()).isIn("LOGREG", "RANDOM_FOREST", "GRADIENT_BOOSTING", "RULES");
        assertThat(body.path("coverage").asInt()).isBetween(0, 7);

        if (body.path("coverage").asInt() >= 4) {
            assertThat(body.path("score").isNumber()).isTrue();
            assertThat(body.path("score").asInt()).isBetween(0, 100);
            assertThat(body.path("factors").isArray()).isTrue();
            assertThat(body.path("factors").size()).isBetween(1, 5);
        } else {
            // FR-RSK-6: при недостатке данных уровень NONE и балл не показывается
            assertThat(body.path("level").asText()).isEqualTo("NONE");
            assertThat(body.path("score").isNull()).isTrue();
        }
    }

    @Test
    void radarReturnsTotalsAndRowsInScope() {
        ApiClient hr = hrClient();
        TestData.EmployeeActivity data =
                TestData.seedEmployeeWithActivity(this, hr, "risk-radar@keepsense.test", "Радар Тестов");
        hr.post("/api/v1/risk/" + data.employeeId() + "/recalculate", null);

        ApiClient.ApiResponse radar = hr.get("/api/v1/risk?size=100");
        assertThat(radar.status()).isEqualTo(200);
        assertThat(radar.json().path("rows").path("items").isArray()).isTrue();
        assertThat(radar.json().path("totals").path("total").asInt()).isGreaterThan(0);

        JsonNode row = findRow(radar, data.employeeId().toString());
        assertThat(row.path("employeeName").asText()).contains("Радар");
        assertThat(row.path("level").asText()).isNotBlank();
    }

    @Test
    void employeeCannotSeeOwnRisk() {
        ApiClient employee = employeeClient();
        String employeeId = employee.get("/api/v1/me").json().path("user").path("employeeId").asText();
        ApiClient.ApiResponse response = employee.get("/api/v1/risk/" + employeeId);
        // BR-PRIV-1: индивидуальный риск не отдаётся сотруднику ни через какой эндпоинт
        assertThat(response.status()).isEqualTo(403);
    }

    @Test
    void simulateDoesNotCreateSnapshot() {
        ApiClient hr = hrClient();
        TestData.EmployeeActivity data =
                TestData.seedEmployeeWithActivity(this, hr, "risk-sim@keepsense.test", "Симулятор Тестов");
        hr.post("/api/v1/risk/" + data.employeeId() + "/recalculate", null);

        int historyBefore = hr.get("/api/v1/risk/" + data.employeeId()).json().path("history").size();
        ApiClient.ApiResponse simulated = hr.post(
                "/api/v1/risk/simulate",
                Map.of(
                        "employeeId", data.employeeId().toString(),
                        "features", Map.of("workload_index", 0.2, "overtime_ratio", 0.0)));
        assertThat(simulated.status()).isEqualTo(200);
        assertThat(simulated.json().path("probability").asDouble()).isBetween(0.0, 1.0);
        assertThat(simulated.json().path("score").asInt()).isBetween(0, 100);

        int historyAfter = hr.get("/api/v1/risk/" + data.employeeId()).json().path("history").size();
        assertThat(historyAfter).isEqualTo(historyBefore);
    }

    @Test
    void managerCannotSeeCostUnderRisk() {
        ApiClient manager = managerClient();
        // FR-RSK-7, 5.11: стоимость под риском — только при salary.read
        assertThat(manager.get("/api/v1/risk/cost").status()).isEqualTo(403);
    }

    @Test
    void ownerSeesCostInOwnScope() {
        ownerClient();
        ApiClient hr = hrClient();
        TestData.EmployeeActivity data =
                TestData.seedEmployeeWithActivity(this, hr, "risk-cost@keepsense.test", "Стоимость Тестов");
        hr.post("/api/v1/risk/" + data.employeeId() + "/recalculate", null);

        ApiClient owner = ownerClient();
        ApiClient.ApiResponse cost = owner.get("/api/v1/risk/cost");
        assertThat(cost.status()).isEqualTo(200);
        assertThat(cost.json().path("currency").asText()).isNotBlank();
        assertThat(cost.json().has("amount")).isTrue();
    }

    private JsonNode findRow(ApiClient.ApiResponse radar, String employeeId) {
        for (JsonNode item : radar.json().path("rows").path("items")) {
            if (employeeId.equals(item.path("employeeId").asText())) {
                return item;
            }
        }
        throw new AssertionError("Сотрудник не найден в радаре: " + employeeId);
    }
}
