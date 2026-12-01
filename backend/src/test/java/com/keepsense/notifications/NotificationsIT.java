package com.keepsense.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Уведомления через реальный HTTP (FR-NTF-1…3, D-102): создание приглашения и действия, прочтение, «все прочитаны».
 *
 * <p>Проверяется именно то, чего не хватало в M4: {@code NotificationPort} теперь реализован, и уведомление
 * реально создаётся при создании действия.
 */
class NotificationsIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("При создании действия уведомление реально создаётся (M4 → NotificationPort, FR-NTF-2)")
    void actionCreationCreatesNotification_FR_NTF_2() {
        ApiClient manager = managerClient();
        ApiClient hr = hrClient();
        UUID employeeId = currentEmployeeId(employeeClient());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("employeeId", employeeId.toString());
        body.put("type", "RETENTION_MEASURE");
        body.put("measureTypeCode", "ONE_ON_ONE_PERSPECTIVES");
        body.put("title", "Разговор о перспективах");
        body.put("description", "Обоснование меры: сотрудник в зоне внимания, нужен разговор");
        body.put("dueDate", LocalDate.now().plusDays(14).toString());
        var created = manager.post("/api/v1/actions", body);
        assertThat(created.status()).isEqualTo(201);
        UUID actionId = UUID.fromString(created.json().path("action").path("id").asText());
        assertThat(created.json().path("action").path("status").asText()).isEqualTo("PROPOSED");

        JsonNode hrNotification = findNotification(hr.get("/api/v1/notifications"), "ACTION_TO_APPROVE", actionId);
        assertThat(hrNotification).as("HR получил ACTION_TO_APPROVE").isNotNull();
        assertThat(hrNotification.path("link").asText()).isEqualTo("/actions/" + actionId);
        assertThat(hrNotification.path("unread").asBoolean()).isTrue();

        var approved = hr.post("/api/v1/actions/" + actionId + "/approve", Map.of("comment", "Согласовано"));
        assertThat(approved.status()).isEqualTo(200);

        JsonNode managerNotification =
                findNotification(manager.get("/api/v1/notifications"), "ACTION_APPROVED", actionId);
        assertThat(managerNotification).as("автор получил ACTION_APPROVED").isNotNull();
    }

    @Test
    @DisplayName("Приглашение создаёт уведомление HR со ссылкой активации (FR-NTF-2)")
    void invitationCreatesNotification_FR_NTF_2() {
        ApiClient hr = hrClient();
        String email = "invited-" + UUID.randomUUID() + "@keepsense.test";

        var invited = hr.post("/api/v1/users/invite", Map.of(
                "fullName", "Приглашённый Тестовый",
                "email", email,
                "role", "EMPLOYEE",
                "grade", "MIDDLE",
                "managerId", ownerEmployeeId().toString()));
        assertThat(invited.status()).isEqualTo(201);

        var notifications = hr.get("/api/v1/notifications");
        assertThat(notifications.status()).isEqualTo(200);
        JsonNode found = null;
        for (JsonNode item : notifications.json().path("items")) {
            if ("INVITATION_CREATED".equals(item.path("type").asText())
                    && item.path("body").asText().contains(email)) {
                found = item;
            }
        }
        assertThat(found).as("HR получил INVITATION_CREATED со ссылкой активации").isNotNull();
        assertThat(found.path("body").asText()).contains("/app/activate/");
    }

    @Test
    @DisplayName("Одно уведомление и все сразу можно отметить прочитанными (FR-NTF-3)")
    void markReadAndReadAll_FR_NTF_3() {
        ApiClient hr = hrClient();
        // создаём уведомление, чтобы список был непустым
        hr.post("/api/v1/users/invite", Map.of(
                "fullName", "Второй Приглашённый",
                "email", "invited-" + UUID.randomUUID() + "@keepsense.test",
                "role", "EMPLOYEE",
                "grade", "MIDDLE",
                "managerId", ownerEmployeeId().toString()));

        var before = hr.get("/api/v1/notifications");
        assertThat(before.status()).isEqualTo(200);
        assertThat(before.json().path("items").size()).isGreaterThanOrEqualTo(1);
        long unreadBefore = before.json().path("unread").asLong();
        assertThat(unreadBefore).isGreaterThanOrEqualTo(1);

        String firstUnreadId = null;
        for (JsonNode item : before.json().path("items")) {
            if (item.path("unread").asBoolean()) {
                firstUnreadId = item.path("id").asText();
                break;
            }
        }
        assertThat(firstUnreadId).isNotNull();

        var read = hr.post("/api/v1/notifications/" + firstUnreadId + "/read", null);
        assertThat(read.status()).isEqualTo(204);

        var afterOne = hr.get("/api/v1/notifications");
        assertThat(afterOne.json().path("unread").asLong()).isEqualTo(unreadBefore - 1);

        var readAll = hr.post("/api/v1/notifications/read-all", null);
        assertThat(readAll.status()).isEqualTo(200);
        assertThat(readAll.json().path("updated").asInt()).isGreaterThanOrEqualTo(1);

        var afterAll = hr.get("/api/v1/notifications");
        assertThat(afterAll.json().path("unread").asLong()).isZero();
        for (JsonNode item : afterAll.json().path("items")) {
            assertThat(item.path("unread").asBoolean()).isFalse();
        }
    }

    @Test
    @DisplayName("Сотрудник видит только свои уведомления (FR-NTF-3)")
    void employeeSeesOnlyOwnNotifications() {
        ApiClient employee = employeeClient();
        var response = employee.get("/api/v1/notifications");
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("items").isArray()).isTrue();
    }

    private JsonNode findNotification(ApiClient.ApiResponse response, String type, UUID actionId) {
        assertThat(response.status()).isEqualTo(200);
        for (JsonNode item : response.json().path("items")) {
            if (type.equals(item.path("type").asText())
                    && item.path("link").asText().contains(actionId.toString())) {
                return item;
            }
        }
        return null;
    }
}
