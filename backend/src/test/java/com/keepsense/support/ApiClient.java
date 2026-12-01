package com.keepsense.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * HTTP-клиент для интеграционных тестов: держит cookie-сессию (JSESSIONID + XSRF-TOKEN) и CSRF-заголовок, как браузер.
 * Тесты ходят по реальному HTTP, поэтому проверяют и Spring Session, и CSRF, и Problem JSON.
 *
 * <p>Кроме JSON поддерживает multipart-загрузку файла (импорт CSV, M6) и чтение CSV-ответов.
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
        return send("GET", path, null, Map.of());
    }

    /** GET с другим {@code Accept}: CSV-отчёты нельзя запрашивать как JSON. */
    public ApiResponse getCsv(String path) {
        return send("GET", path, null, Map.of("Accept", "text/csv"));
    }

    public ApiResponse post(String path, Object body) {
        ensureCsrf();
        return send("POST", path, body, Map.of());
    }

    /** POST с дополнительными заголовками: {@code Idempotency-Key} (6.6) и подобные. */
    public ApiResponse post(String path, Object body, Map<String, String> headers) {
        ensureCsrf();
        return send("POST", path, body, headers);
    }

    public ApiResponse patch(String path, Object body) {
        ensureCsrf();
        return send("PATCH", path, body, Map.of());
    }

    public ApiResponse put(String path, Object body) {
        ensureCsrf();
        return send("PUT", path, body, Map.of());
    }

    public ApiResponse delete(String path) {
        ensureCsrf();
        return send("DELETE", path, null, Map.of());
    }

    /** POST multipart/form-data с одним файлом в поле {@code file} (FR-IMP-2). */
    public ApiResponse postFile(String path, String fileName, byte[] content) {
        ensureCsrf();
        String boundary = "----KeepSenseBoundary" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try {
            body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            body.write("Content-Type: text/csv; charset=utf-8\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            body.write(content);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось собрать multipart-запрос", e);
        }
        return sendRaw("POST", path, "multipart/form-data; boundary=" + boundary, body.toByteArray(), Map.of());
    }

    /** Логин: поднимает CSRF-токен и отправляет форму входа. */
    public ApiResponse login(String email, String password) {
        return post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private void ensureCsrf() {
        if (csrfToken != null) {
            return;
        }
        ApiResponse response = send("GET", "/api/v1/csrf", null, Map.of());
        if (response.json() != null && response.json().hasNonNull("token")) {
            csrfToken = response.json().path("token").asText();
        }
    }

    private ApiResponse send(String method, String path, Object body, Map<String, String> headers) {
        if (body != null) {
            try {
                return sendRaw(
                        method,
                        path,
                        "application/json",
                        MAPPER.writeValueAsString(body).getBytes(StandardCharsets.UTF_8),
                        headers);
            } catch (IOException e) {
                throw new IllegalStateException("Не удалось сериализовать тело запроса", e);
            }
        }
        return sendRaw(method, path, null, null, headers);
    }

    private ApiResponse sendRaw(
            String method, String path, String contentType, byte[] body, Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(Duration.ofSeconds(60))
                    .header("Accept", headers.getOrDefault("Accept", "application/json"));
            if (csrfToken != null) {
                builder.header("X-XSRF-TOKEN", csrfToken);
            }
            headers.forEach((name, value) -> {
                if (!"Accept".equalsIgnoreCase(name)) {
                    builder.header(name, value);
                }
            });
            if (contentType != null) {
                builder.header("Content-Type", contentType);
            }
            if (body != null) {
                builder.method(method, HttpRequest.BodyPublishers.ofByteArray(body));
            } else if ("GET".equals(method)) {
                builder.GET();
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<String> response =
                    http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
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
