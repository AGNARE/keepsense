package com.keepsense.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Сквозной тест M0: bootstrap организации, вход, /me с permissions, выход, защита от анонимного доступа. */
class SetupAndAuthIT extends AbstractIntegrationTest {

    @Test
    void bootstrapCreatesOrganizationWithOwnerPermissions() {
        ApiClient owner = ownerClient();
        ApiClient.ApiResponse me = owner.get("/api/v1/me");

        assertThat(me.status()).isEqualTo(200);
        assertThat(me.json().path("user").path("role").asText()).isEqualTo("OWNER");
        assertThat(me.json().path("organization").path("currency").asText()).isEqualTo("KGS");
        String permissions = me.json().path("permissions").toString();
        assertThat(permissions).contains("org.settings.manage");
        assertThat(permissions).contains("risk.read");
        assertThat(permissions).contains("action.approve", "action.propose", "metrics.read");
    }

    @Test
    void repeatedSetupIsNotAvailable() {
        ownerClient();
        ApiClient anonymous = newClient();
        ApiClient.ApiResponse setup = anonymous.post("/api/v1/setup", Map.of(
                "organizationName", "Вторая компания",
                "currency", "KGS",
                "timezone", "Asia/Bishkek",
                "fullName", "Кто-то",
                "email", "second@keepsense.test",
                "password", "Str0ngPassw0rd!"));
        assertThat(setup.status()).isEqualTo(404);
    }

    @Test
    void anonymousIsRejectedAndLoginWorks() {
        ownerClient();
        ApiClient anonymous = newClient();
        assertThat(anonymous.get("/api/v1/me").status()).isEqualTo(401);

        ApiClient wrongPassword = newClient();
        assertThat(wrongPassword.login(OWNER_EMAIL, "wrong-password").status()).isEqualTo(401);

        ApiClient owner = newClient();
        ApiClient.ApiResponse login = owner.login(OWNER_EMAIL, OWNER_PASSWORD);
        assertThat(login.status()).isEqualTo(200);
        assertThat(login.json().path("user").path("email").asText()).isEqualTo(OWNER_EMAIL);

        assertThat(owner.post("/api/v1/auth/logout", null).status()).isEqualTo(204);
        assertThat(owner.get("/api/v1/me").status()).isEqualTo(401);
    }

    @Test
    void postWithoutCsrfTokenIsRejectedOnProtectedEndpoint() {
        ownerClient();
        ApiClient client = newClient();
        // без GET /api/v1/csrf в cookie нет XSRF-TOKEN — защищённый POST должен быть отклонён фильтром CSRF
        ApiClient.ApiResponse response = client.post("/api/v1/auth/password/change", Map.of(
                "currentPassword", "Str0ngPassw0rd!", "newPassword", "An0therPassw0rd!"));
        assertThat(response.status()).isIn(401, 403);
        assertThat(response.json().path("code").asText()).isIn("ACCESS_DENIED", "UNAUTHENTICATED");
    }
}
