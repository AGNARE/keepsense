package com.keepsense.identity.api;

import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Точка получения CSRF-токена для SPA: токен дублируется в cookie {@code XSRF-TOKEN} (решение 16.4). */
@RestController
public class CsrfController {

    @GetMapping("/api/v1/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }
}
