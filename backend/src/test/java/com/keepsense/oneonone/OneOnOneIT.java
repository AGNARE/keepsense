package com.keepsense.oneonone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Встречи 1:1 через реальный HTTP (ТЗ 4.5, 8.4): назначение, завершение, отмена и приватность заметок.
 */
class OneOnOneIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("Руководитель назначает и завершает встречу, заметки видит только автор (FR-1ON1-1, FR-1ON1-4)")
    void managerSchedulesAndCompletes_FR_1ON1_1() {
        ApiClient manager = managerClient();
        ApiClient hr = hrClient();
        UUID employeeId = currentEmployeeId(employeeClient());

        var created = manager.post("/api/v1/one-on-ones", Map.of(
                "employeeId", employeeId.toString(),
                "scheduledAt", Instant.now().plusSeconds(86_400).toString(),
                "topic", "Разговор о перспективах"));
        assertThat(created.status()).isEqualTo(201);
        UUID meetingId = UUID.fromString(created.json().path("id").asText());
        assertThat(created.json().path("status").asText()).isEqualTo("PLANNED");
        assertThat(created.json().hasNonNull("notes")).isFalse();

        var notes = manager.patch("/api/v1/one-on-ones/" + meetingId, Map.of("notes", "Обсудили рост"));
        assertThat(notes.status()).isEqualTo(200);
        assertThat(notes.json().path("notes").asText()).isEqualTo("Обсудили рост");

        // сотрудник — участник, но не автор: заметок не видит
        JsonNode employeeView = findMeeting(employeeClient().get("/api/v1/one-on-ones?scope=mine"), meetingId);
        assertThat(employeeView).isNotNull();
        assertThat(employeeView.hasNonNull("notes")).isFalse();
        // HR видит факт, дату и статус, но не текст
        JsonNode hrView = findMeeting(hr.get("/api/v1/one-on-ones?scope=team"), meetingId);
        assertThat(hrView).isNotNull();
        assertThat(hrView.hasNonNull("notes")).isFalse();

        var completed = manager.post("/api/v1/one-on-ones/" + meetingId + "/complete", Map.of());
        assertThat(completed.status()).isEqualTo(200);
        assertThat(completed.json().path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.json().hasNonNull("completedAt")).isTrue();
    }

    @Test
    @DisplayName("Встречу можно отменить из интерфейса, а не только через форму (FR-1ON1-2)")
    void meetingCanBeCancelled_FR_1ON1_2() {
        ApiClient manager = managerClient();
        UUID employeeId = currentEmployeeId(employeeClient());

        var created = manager.post("/api/v1/one-on-ones", Map.of(
                "employeeId", employeeId.toString(),
                "scheduledAt", Instant.now().plusSeconds(172_800).toString(),
                "topic", "Плановое 1:1"));
        assertThat(created.status()).isEqualTo(201);
        UUID meetingId = UUID.fromString(created.json().path("id").asText());

        var cancelled = manager.post("/api/v1/one-on-ones/" + meetingId + "/cancel", null);
        assertThat(cancelled.status()).isEqualTo(200);
        assertThat(cancelled.json().path("status").asText()).isEqualTo("CANCELLED");

        var completed = manager.post("/api/v1/one-on-ones/" + meetingId + "/complete", Map.of());
        assertThat(completed.status()).isEqualTo(409);
        assertThat(completed.json().path("code").asText()).isEqualTo("INVALID_TRANSITION");
    }

    @Test
    @DisplayName("Сотрудник видит свои встречи, но не может их назначать (FR-1ON1-1)")
    void employeeSeesOwnButCannotManage() {
        ApiClient manager = managerClient();
        ApiClient employee = employeeClient();
        UUID employeeId = currentEmployeeId(employee);

        var created = manager.post("/api/v1/one-on-ones", Map.of(
                "employeeId", employeeId.toString(),
                "scheduledAt", Instant.now().plusSeconds(259_200).toString(),
                "topic", "Еженедельная встреча"));
        assertThat(created.status()).isEqualTo(201);
        UUID meetingId = UUID.fromString(created.json().path("id").asText());

        var mine = employee.get("/api/v1/one-on-ones?scope=mine");
        assertThat(mine.status()).isEqualTo(200);
        assertThat(findMeeting(mine, meetingId)).isNotNull();

        var forbidden = employee.post("/api/v1/one-on-ones", Map.of(
                "employeeId", manager.get("/api/v1/me").json().path("user").path("employeeId").asText(),
                "scheduledAt", Instant.now().plusSeconds(86_400).toString()));
        assertThat(forbidden.status()).isEqualTo(403);
    }

    @Test
    @DisplayName("Сотрудник получает уведомление о назначенной встрече (FR-NTF-2)")
    void employeeIsNotified_FR_NTF_2() {
        ApiClient manager = managerClient();
        ApiClient employee = employeeClient();
        UUID employeeId = currentEmployeeId(employee);

        var created = manager.post("/api/v1/one-on-ones", Map.of(
                "employeeId", employeeId.toString(),
                "scheduledAt", Instant.now().plusSeconds(345_600).toString(),
                "topic", "Встреча с уведомлением"));
        assertThat(created.status()).isEqualTo(201);
        UUID meetingId = UUID.fromString(created.json().path("id").asText());

        var notifications = employee.get("/api/v1/notifications");
        assertThat(notifications.status()).isEqualTo(200);
        boolean found = false;
        for (JsonNode item : notifications.json().path("items")) {
            if ("ONE_ON_ONE_SCHEDULED".equals(item.path("type").asText())
                    && item.path("link").asText().contains(meetingId.toString())) {
                found = true;
            }
        }
        assertThat(found)
                .as("уведомление ONE_ON_ONE_SCHEDULED со ссылкой на встречу")
                .isTrue();
    }

    @Test
    @DisplayName("Правка темы и времени доступна организатору (FR-1ON1-2)")
    void organizerEditsTopicAndTime_FR_1ON1_2() {
        ApiClient manager = managerClient();
        UUID employeeId = currentEmployeeId(employeeClient());
        var created = manager.post("/api/v1/one-on-ones", Map.of(
                "employeeId", employeeId.toString(),
                "scheduledAt", Instant.now().plusSeconds(432_000).toString(),
                "topic", "Черновая тема"));
        UUID meetingId = UUID.fromString(created.json().path("id").asText());

        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put("topic", "Итоги месяца");
        var updated = manager.patch("/api/v1/one-on-ones/" + meetingId, patch);
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.json().path("topic").asText()).isEqualTo("Итоги месяца");
    }

    private JsonNode findMeeting(ApiClient.ApiResponse response, UUID meetingId) {
        assertThat(response.status()).isEqualTo(200);
        for (JsonNode item : response.json()) {
            if (meetingId.toString().equals(item.path("id").asText())) {
                return item;
            }
        }
        return null;
    }
}
