package com.keepsense.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.notifications.scheduler.MonthlyKpiCalc;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code MonthlyKpiCalc} (ТЗ 6.4): KPI за прошедший месяц считается по всем активным, а напоминание
 * «нужна оценка» уходит ровно один раз за месяц — повторный прогон джоба ничего не дублирует.
 *
 * <p>Дата фиксирована (1 марта), чтобы тест не зависел от дня запуска: напоминание по правилу FR отправляется
 * только с 1-го по 5-е число.
 */
class MonthlyKpiCalcIT extends AbstractIntegrationTest {

    private static final Instant FIRST_DAY_OF_MONTH = Instant.parse("2026-03-01T03:00:00Z");

    @Autowired
    private MonthlyKpiCalc monthlyKpiCalc;

    @Test
    @DisplayName("KPI за прошедший месяц и одно напоминание об оценке на месяц")
    void computesKpiAndSendsRatingReminderOnce() {
        // Гарантируем, что у руководителя есть команда: иначе напоминать не о чем.
        employeeClient();
        managerClient();

        ApiClient manager = managerClient();
        long before = ratingNotifications(manager);

        MonthlyKpiCalc.Result first = monthlyKpiCalc.run(FIRST_DAY_OF_MONTH);
        assertThat(first.employees()).isGreaterThan(0);
        long afterFirst = ratingNotifications(manager);
        if (first.notified() > 0) {
            assertThat(afterFirst).isEqualTo(before + 1);
        } else {
            assertThat(afterFirst).isEqualTo(before);
        }

        MonthlyKpiCalc.Result second = monthlyKpiCalc.run(FIRST_DAY_OF_MONTH.plusSeconds(3600));
        assertThat(second.notified()).isZero();
        assertThat(ratingNotifications(manager)).isEqualTo(afterFirst);
    }

    private long ratingNotifications(ApiClient client) {
        var response = client.get("/api/v1/notifications");
        assertThat(response.status()).isEqualTo(200);
        long count = 0;
        for (JsonNode notification : response.json().path("items")) {
            if ("RATING_REQUIRED".equals(notification.path("type").asText())) {
                count++;
            }
        }
        return count;
    }
}
