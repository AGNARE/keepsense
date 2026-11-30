package com.keepsense.support;

import java.util.Map;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * База интеграционных тестов: реальный HTTP на случайном порту, встроенный PostgreSQL 16.
 *
 * <p>Организация создаётся один раз на весь прогон ({@link #ownerClient()}), поэтому тесты ведут себя как настоящие
 * пользователи, а не как изолированные песочницы. Тестовые данные помечаются уникальными e-mail.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "embedded-db"})
public abstract class AbstractIntegrationTest {

    public static final String OWNER_EMAIL = "owner@keepsense.test";
    public static final String OWNER_PASSWORD = "Str0ngPassw0rd!";
    public static final String HR_EMAIL = "hr@keepsense.test";
    public static final String HR_PASSWORD = "Str0ngPassw0rd!";

    private static final Object BOOTSTRAP_LOCK = new Object();
    private static volatile boolean bootstrapped;
    private static volatile String ownerOrganizationName;

    @LocalServerPort
    protected int port;

    protected String baseUrl() {
        return "http://localhost:" + port;
    }

    protected ApiClient newClient() {
        return new ApiClient(baseUrl());
    }

    /** Клиент владельца: при первом обращении создаёт организацию через /setup, затем просто логинится. */
    protected ApiClient ownerClient() {
        synchronized (BOOTSTRAP_LOCK) {
            ApiClient client = new ApiClient(baseUrl());
            if (!bootstrapped) {
                var status = client.get("/api/v1/setup/status");
                boolean configured = status.json() != null && status.json().path("configured").asBoolean(false);
                if (!configured) {
                    var created = client.post("/api/v1/setup", Map.of(
                            "organizationName", "KeepSense Demo",
                            "currency", "KGS",
                            "timezone", "Asia/Bishkek",
                            "fullName", "Владелец Демо",
                            "email", OWNER_EMAIL,
                            "password", OWNER_PASSWORD));
                    if (created.status() != 201 && created.status() != 200) {
                        throw new IllegalStateException("Bootstrap failed: " + created.status() + " " + created.body());
                    }
                    bootstrapped = true;
                    ownerOrganizationName = created.json().path("organization").path("name").asText();
                    return client;
                }
                bootstrapped = true;
            }
            var login = client.login(OWNER_EMAIL, OWNER_PASSWORD);
            if (login.status() != 200) {
                throw new IllegalStateException("Owner login failed: " + login.status() + " " + login.body());
            }
            return client;
        }
    }
}
