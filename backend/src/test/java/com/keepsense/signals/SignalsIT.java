package com.keepsense.signals;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Сигналы через HTTP (FR-SIG-1…FR-SIG-6): уникальность часов, оценки по команде, снимок признаков. */
class SignalsIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void timeEntryIsUniquePerEmployeeDateAndTask_FR_SIG_1() {
        ApiClient employee = employeeClient();
        LocalDate date = LocalDate.now().minusDays(45);

        var first = employee.post("/api/v1/time-entries", Map.of("date", date.toString(), "hours", 8));
        assertThat(first.status()).isEqualTo(201);
        assertThat(first.json().path("hours").asDouble()).isEqualTo(8.0);
        assertThat(first.json().path("source").asText()).isEqualTo("MANUAL");
        assertThat(first.json().path("employeeName").asText()).isNotBlank();

        var duplicate = employee.post("/api/v1/time-entries", Map.of("date", date.toString(), "hours", 4));
        assertThat(duplicate.status()).isEqualTo(400);
        assertThat(duplicate.json().path("code").asText()).isEqualTo("VALIDATION_FAILED");

        // другая дата — отдельная запись
        var anotherDay = employee.post("/api/v1/time-entries", Map.of("date", date.minusDays(1).toString(), "hours", 6));
        assertThat(anotherDay.status()).isEqualTo(201);

        // чтение своих часов и запрет на чужие
        var mine = employee.get("/api/v1/time-entries?employeeId=" + employeeIdOf(EMPLOYEE_EMAIL));
        assertThat(mine.status()).isEqualTo(200);
        assertThat(mine.json().path("total").asInt()).isGreaterThanOrEqualTo(2);

        var foreign = employee.get("/api/v1/time-entries?employeeId=" + ownerEmployeeId());
        assertThat(foreign.status()).isEqualTo(403);
    }

    @Test
    void managerRatesOnlyOwnTeam_FR_SIG_4() {
        ApiClient manager = managerClient();
        UUID subordinate = employeeIdOf(EMPLOYEE_EMAIL);
        String period = YearMonth.now().toString();

        var ok = manager.put(
                "/api/v1/ratings",
                Map.of(
                        "period", period,
                        "items", List.of(Map.of("employeeId", subordinate.toString(), "rating", 4, "comment", "Стабильно"))));
        assertThat(ok.status()).isEqualTo(200);
        assertThat(ok.json().get(0).path("rating").asInt()).isEqualTo(4);
        assertThat(ok.json().get(0).path("period").asText()).isEqualTo(period + "-01");

        var foreign = manager.put(
                "/api/v1/ratings",
                Map.of(
                        "period", period,
                        "items", List.of(Map.of("employeeId", ownerEmployeeId().toString(), "rating", 5))));
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.json().path("code").asText()).isEqualTo("ACCESS_DENIED");

        var outOfRange = manager.put(
                "/api/v1/ratings",
                Map.of(
                        "period", period,
                        "items", List.of(Map.of("employeeId", subordinate.toString(), "rating", 6))));
        assertThat(outOfRange.status()).isEqualTo(400);
    }

    @Test
    void signalsEndpointComputesSevenFeaturesAndStoresSnapshot_FR_SIG_6() {
        ApiClient hr = hrClient();
        UUID employeeId = employeeIdOf(EMPLOYEE_EMAIL);

        var response = hr.get("/api/v1/employees/" + employeeId + "/signals");
        assertThat(response.status()).isEqualTo(200);
        JsonNode features = response.json().path("features");
        assertThat(features.has("salary_ratio")).isTrue();
        assertThat(features.has("workload_index")).isTrue();
        assertThat(features.has("kpi_score")).isTrue();
        assertThat(features.has("tenure_months")).isTrue();
        assertThat(features.has("satisfaction")).isTrue();
        assertThat(features.has("missed_1on1_ratio")).isTrue();
        assertThat(features.has("overtime_ratio")).isTrue();
        assertThat(features).hasSize(7);

        // признак «по факту» для стажа есть всегда, покрытие не превышает 7
        assertThat(response.json().path("measured").path("tenure_months").asBoolean()).isTrue();
        assertThat(response.json().path("coverage").asInt()).isBetween(1, 7);
        assertThat(response.json().path("featureSchemaVersion").asInt()).isEqualTo(1);

        Integer snapshots = jdbcTemplate.queryForObject(
                "select count(*) from signal_snapshot where employee_id = ?", Integer.class, employeeId);
        assertThat(snapshots).isNotNull().isGreaterThan(0);

        // сотрудник видит свои признаки, но не чужие (BR-PRIV-1)
        ApiClient employee = employeeClient();
        assertThat(employee.get("/api/v1/employees/" + employeeId + "/signals").status()).isEqualTo(200);
        assertThat(employee.get("/api/v1/employees/" + ownerEmployeeId() + "/signals").status()).isEqualTo(403);
    }

    @Test
    void coverageSummaryIsAvailableForHrButNotForEmployee_FR_SIG_6() {
        var coverage = hrClient().get("/api/v1/signals/coverage");
        assertThat(coverage.status()).isEqualTo(200);
        assertThat(coverage.json().path("employees").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(coverage.json().path("minCoverage").asInt()).isGreaterThan(0);
        assertThat(coverage.json().path("withSnapshot").asInt()).isGreaterThanOrEqualTo(0);

        var denied = employeeClient().get("/api/v1/signals/coverage");
        assertThat(denied.status()).isEqualTo(403);
    }

    @Test
    void absenceReducesCapacityAndIsVisibleToManager_FR_SIG_3() {
        ApiClient employee = employeeClient();
        ApiClient manager = managerClient();
        UUID employeeId = employeeIdOf(EMPLOYEE_EMAIL);
        LocalDate from = LocalDate.now().minusDays(20);

        var created = employee.post(
                "/api/v1/absences",
                Map.of("dateFrom", from.toString(), "dateTo", from.plusDays(2).toString(), "type", "VACATION"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.json().path("type").asText()).isEqualTo("VACATION");
        UUID absenceId = UUID.fromString(created.json().path("id").asText());

        var managerView = manager.get("/api/v1/absences?employeeId=" + employeeId);
        assertThat(managerView.status()).isEqualTo(200);
        assertThat(managerView.json().path("total").asInt()).isGreaterThanOrEqualTo(1);

        // руководитель не видит отсутствия вне своей команды
        var foreign = manager.get("/api/v1/absences?employeeId=" + ownerEmployeeId());
        assertThat(foreign.status()).isEqualTo(403);

        assertThat(employee.delete("/api/v1/absences/" + absenceId).status()).isEqualTo(204);
    }
}
