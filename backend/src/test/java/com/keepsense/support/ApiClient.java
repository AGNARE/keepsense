package com.keepsense.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * HTTP-клиент для интеграционных тестов: держит cookie-сессию (JSESSIONID + XSRF-TOKEN) и CSRF-заголовок, как браузер.
 * Тесты ходят по реальному HTTP, поэтому проверяют и Spring Session, и CSRF, и Problem JSON.
 */
public final class ApiClient {

    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();

    private final HttpClient http;
    private final String baseUrl;
    private String csrfToken;

    public ApiClient(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public record ApiResponse(int status, String body, JsonNode json) {

        public String text(String field) {
            return json == null ? null : json.path(field).asText(null);
        }
    }

    public ApiResponse get(String path) {
        return send("GET", path, null);
    }

    public ApiResponse post(String path, Object body) {
        ensureCsrf();
        return send("POST", path, body);
    }

    /** POST с дополнительными заголовками: {@code Idempotency-Key} (6.6) и подобные. */
    public ApiResponse post(String path, Object body, Map<String, String> headers) {
        ensureCsrf();
        return send("POST", path, body, headers);
    }

    public ApiResponse patch(String path, Object body) {
        ensureCsrf();
        return send("PATCH", path, body);
    }

    public ApiResponse put(String path, Object body) {
        ensureCsrf();
        return send("PUT", path, body);
    }

    public ApiResponse delete(String path) {
        ensureCsrf();
        return send("DELETE", path, null);
    }

    /** Логин: поднимает CSRF-токен и отправляет форму входа. */
    public ApiResponse login(String email, String password) {
        return post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private void ensureCsrf() {
        if (csrfToken != null) {
            return;
        }
        ApiResponse response = send("GET", "/api/v1/csrf", null);
        if (response.json() != null && response.json().hasNonNull("token")) {
            csrfToken = response.json().path("token").asText();
        }
    }

    private ApiResponse send(String method, String path, Object body) {
        return send(method, path, body, Map.of());
    }

    private ApiResponse send(String method, String path, Object body, Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(30))
                    .header("Accept", "application/json");
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
            }
            headers.forEach(builder::header);
            if (body != null) {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body)));
            } else if ("GET".equals(method)) {
                builder.GET();
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode json = null;
            if (response.body() != null && !response.body().isBlank()) {
                try {
                    json = MAPPER.readTree(response.body());
                } catch (IOException ignored) {
                    json = null;
                }
            }
            return new ApiResponse(response.statusCode(), response.body(), json);
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("HTTP-запрос не выполнен: " + method + " " + path, e);
        }
    }
}
