package com.keepsense.identity.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.error.ApiErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Абсолютный таймаут сессии (24 ч по умолчанию): Spring Session умеет только idle-таймаут, поэтому дата входа
 * хранится в атрибуте и проверяется здесь (раздел 3.7).
 */
@Component
public class AbsoluteSessionTimeoutFilter extends OncePerRequestFilter {

    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public AbsoluteSessionTimeoutFilter(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object loginAt = session.getAttribute(SessionService.LOGIN_AT);
            if (loginAt instanceof Long millis) {
                Instant absoluteDeadline = Instant.ofEpochMilli(millis)
                        .plus(properties.getSecurity().getSessionAbsoluteTimeout());
                if (Instant.now().isAfter(absoluteDeadline)) {
                    session.invalidate();
                    writeUnauthorized(response);
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                ApiErrorCode.UNAUTHENTICATED.status(), "Сессия истекла, войдите снова");
        problem.setTitle("Требуется вход");
        problem.setProperty("code", ApiErrorCode.UNAUTHENTICATED.name());
        problem.setProperty("timestamp", Instant.now().toString());
        response.setStatus(ApiErrorCode.UNAUTHENTICATED.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(
                response.getWriter(),
                java.util.Map.of(
                        "type", URI.create("urn:keepsense:error:unauthenticated").toString(),
                        "title", "Требуется вход",
                        "status", 401,
                        "detail", "Сессия истекла, войдите снова",
                        "code", ApiErrorCode.UNAUTHENTICATED.name(),
                        "timestamp", Instant.now().toString()));
    }
}
