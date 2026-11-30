package com.keepsense.identity.service;

import com.keepsense.shared.security.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;

/**
 * Создание и завершение серверной сессии. Абсолютный таймаут (24 ч) хранится в атрибуте сессии и проверяется
 * {@link AbsoluteSessionTimeoutFilter}.
 */
@Service
public class SessionService {

    public static final String LOGIN_AT = "keepsense.loginAt";

    private final HttpSessionSecurityContextRepository repository = new HttpSessionSecurityContextRepository();

    /** Вход: фиксирует контекст в сессии и ротирует идентификатор сессии (защита от fixation). */
    public void authenticate(AuthPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.authorities()));
        SecurityContextHolder.setContext(context);
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute(LOGIN_AT, Instant.now().toEpochMilli());
        repository.saveContext(context, request, response);
    }

    public void invalidate(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }
}
