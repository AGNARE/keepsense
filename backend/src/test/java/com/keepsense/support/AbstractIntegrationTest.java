package com.keepsense.support;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * База интеграционных тестов: реальный HTTP на случайном порту, встроенный PostgreSQL 16.
 *
 * <p>Организация создаётся один раз на весь прогон ({@link #ownerClient()}), поэтому тесты ведут себя как настоящие
 * пользователи, а не как изолированные песочницы. Тестовые данные помечаются уникальными e-mail.
 *
 * <p>Учётные записи {@code HR}, {@code MANAGER} и {@code EMPLOYEE} создаются идемпотентно: если пользователь уже есть,
 * тест просто логинится; если нет — владелец приглашает его через {@code POST /users/invite}, тест активирует
 * приглашение через {@code POST /auth/activate}. Это нужно всем последующим этапам, поэтому методы кешируют клиентов.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "embedded-db"})
public abstract class AbstractIntegrationTest {

    public static final String OWNER_EMAIL = "owner@keepsense.test";
    public static final String OWNER_PASSWORD = "Str0ngPassw0rd!";
    public static final String HR_EMAIL = "hr@keepsense.test";
    public static final String HR_PASSWORD = "Str0ngPassw0rd!";
    public static final String MANAGER_EMAIL = "manager@keepsense.test";
    public static final String EMPLOYEE_EMAIL = "employee@keepsense.test";
    public static final String TEST_PASSWORD = "Str0ngPassw0rd!";

    private static final Object BOOTSTRAP_LOCK = new Object();
    private static final Object USERS_LOCK = new Object();
    private static volatile boolean bootstrapped;
    private static volatile String ownerOrganizationName;

    private static volatile ApiClient hrClient;
    private static volatile ApiClient managerClient;
    private static volatile ApiClient employeeClient;
    private static volatile UUID ownerEmployeeId;
    private static volatile UUID hrEmployeeId;
    private static volatile UUID managerEmployeeId;
    private static volatile UUID employeeEmployeeId;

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

    /** Сотрудник-владелец организации. */
    protected UUID ownerEmployeeId() {
        ownerClient();
        synchronized (USERS_LOCK) {
            if (ownerEmployeeId == null) {
                ownerEmployeeId = currentEmployeeId(ownerClient());
            }
            return ownerEmployeeId;
        }
    }

    /** Клиент HR: права на все проекты, задачи, часы, настройки и приглашения. */
    protected ApiClient hrClient() {
        synchronized (USERS_LOCK) {
            if (hrClient == null) {
                hrEmployeeId = ensureUser("HR Тестовый", HR_EMAIL, "HR", null);
                hrClient = loginClient(HR_EMAIL);
            }
            return hrClient;
        }
    }

    /** Клиент руководителя: его команда — {@link #employeeClient()} (сотрудник подчинён руководителю). */
    protected ApiClient managerClient() {
        synchronized (USERS_LOCK) {
            if (managerClient == null) {
                managerEmployeeId = ensureUser("Руководитель Тестовый", MANAGER_EMAIL, "MANAGER", ownerEmployeeId());
                managerClient = loginClient(MANAGER_EMAIL);
            }
            return managerClient;
        }
    }

    /** Клиент рядового сотрудника: подчинён {@link #managerClient()}. */
    protected ApiClient employeeClient() {
        synchronized (USERS_LOCK) {
            if (employeeClient == null) {
                employeeEmployeeId = ensureUser(
                        "Сотрудник Тестовый", EMPLOYEE_EMAIL, "EMPLOYEE", managerClientEmployeeId());
                employeeClient = loginClient(EMPLOYEE_EMAIL);
            }
            return employeeClient;
        }
    }

    /** Идентификатор сотрудника по e-mail через {@code GET /api/v1/employees?query=}. */
    protected UUID employeeIdOf(String email) {
        if (email == null) {
            throw new IllegalArgumentException("E-mail обязателен");
        }
        ensureTestAccount(email);
        ApiClient owner = ownerClient();
        String query = URLEncoder.encode(email.trim(), StandardCharsets.UTF_8);
        var response = owner.get("/api/v1/employees?size=100&query=" + query);
        if (response.status() != 200) {
            throw new IllegalStateException(
                    "Не удалось получить сотрудников: " + response.status() + " " + response.body());
        }
        for (JsonNode item : response.json().path("items")) {
            if (email.equalsIgnoreCase(item.path("email").asText())) {
                return UUID.fromString(item.path("id").asText());
            }
        }
        throw new IllegalStateException("Сотрудник с e-mail " + email + " не найден");
    }

    /** Идентификатор сотрудника, под которым работает клиент. */
    protected UUID currentEmployeeId(ApiClient client) {
        var me = client.get("/api/v1/me");
        if (me.status() != 200) {
            throw new IllegalStateException("Не удалось получить /me: " + me.status() + " " + me.body());
        }
        return UUID.fromString(me.json().path("user").path("employeeId").asText());
    }

    /**
     * Гарантирует, что общая тестовая учётная запись создана, прежде чем искать её по e-mail.
     *
     * <p>Без этого {@link #employeeIdOf(String)} зависит от порядка тестов: если он вызывается раньше
     * {@link #employeeClient()}, сотрудника ещё нет. Метод делает поиск по e-mail детерминированным.
     */
    private void ensureTestAccount(String email) {
        if (EMPLOYEE_EMAIL.equalsIgnoreCase(email)) {
            employeeClient();
        } else if (MANAGER_EMAIL.equalsIgnoreCase(email)) {
            managerClient();
        } else if (HR_EMAIL.equalsIgnoreCase(email)) {
            hrClient();
        } else if (OWNER_EMAIL.equalsIgnoreCase(email)) {
            ownerClient();
        }
    }

    private UUID managerClientEmployeeId() {
        if (managerEmployeeId == null) {
            managerClient();
        }
        return managerEmployeeId;
    }

    private ApiClient loginClient(String email) {
        ApiClient client = new ApiClient(baseUrl());
        var login = client.login(email, TEST_PASSWORD);
        if (login.status() != 200) {
            throw new IllegalStateException("Login failed for " + email + ": " + login.status() + " " + login.body());
        }
        return client;
    }

    /**
     * Идемпотентно приводит тестовую учётную запись в состояние «активна и пароль известен».
     *
     * <p>Порядок: ищем пользователя в {@code GET /users}; если он активен — ничего не делаем; если приглашён или
     * заблокирован — выписываем новую ссылку активации через {@code reset-password}; если не найден — приглашаем.
     * Никаких прямых обращений к БД: тест идёт тем же путём, что и продукт.
     */
    private UUID ensureUser(String fullName, String email, String role, UUID managerId) {
        ApiClient owner = ownerClient();
        var usersResponse = owner.get("/api/v1/users");
        if (usersResponse.status() != 200) {
            throw new IllegalStateException(
                    "Не удалось получить пользователей: " + usersResponse.status() + " " + usersResponse.body());
        }
        UUID userId = null;
        UUID employeeId = null;
        String status = null;
        for (JsonNode user : usersResponse.json()) {
            if (email.equalsIgnoreCase(user.path("email").asText())) {
                userId = UUID.fromString(user.path("id").asText());
                employeeId = UUID.fromString(user.path("employeeId").asText());
                status = user.path("status").asText();
                break;
            }
        }
        if (userId != null && "ACTIVE".equals(status)) {
            return employeeId;
        }
        String activationPath;
        if (userId != null) {
            if ("BLOCKED".equals(status)) {
                owner.post("/api/v1/users/" + userId + "/unblock", null);
            }
            var reset = owner.post("/api/v1/users/" + userId + "/reset-password", null);
            if (reset.status() != 200) {
                throw new IllegalStateException(
                        "Не удалось выписать ссылку активации: " + reset.status() + " " + reset.body());
            }
            activationPath = reset.json().path("path").asText();
        } else {
            Map<String, Object> body = new HashMap<>();
            body.put("fullName", fullName);
            body.put("email", email);
            body.put("role", role);
            body.put("grade", "MIDDLE");
            if (managerId != null) {
                body.put("managerId", managerId.toString());
            }
            var invite = owner.post("/api/v1/users/invite", body);
            if (invite.status() != 201) {
                throw new IllegalStateException(
                        "Не удалось пригласить " + email + ": " + invite.status() + " " + invite.body());
            }
            activationPath = invite.json().path("activationPath").asText();
            employeeId = UUID.fromString(invite.json().path("employeeId").asText());
        }
        activate(activationPath);
        return employeeId;
    }

    private void activate(String activationPath) {
        if (activationPath == null || activationPath.isBlank()) {
            throw new IllegalStateException("Пустая ссылка активации");
        }
        String token = activationPath.substring(activationPath.lastIndexOf('/') + 1);
        var response = newClient().post("/api/v1/auth/activate", Map.of("token", token, "password", TEST_PASSWORD));
        if (response.status() != 204 && response.status() != 200) {
            throw new IllegalStateException("Активация не удалась: " + response.status() + " " + response.body());
        }
    }
}
