package com.keepsense.shared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Конфигурация безопасности: cookie-сессии, CSRF double-submit (решение 16.4), Problem JSON на 401/403.
 *
 * <p>Авторизация строится на permission-кодах (раздел 3.2), проверки — на бэкенде: {@code @PreAuthorize} на
 * контроллерах и {@code AccessPolicy} в сервисах.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // Argon2id, параметры Spring Security по умолчанию (16 МБ, 2 итерации, 1 поток)
        return Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    public SecurityFilterChain apiFilterChain(
            HttpSecurity http, ObjectMapper objectMapper, AuthenticationEntryPoint entryPoint, AccessDeniedHandler deniedHandler)
            throws Exception {

        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookiePath("/");

        http.securityMatcher("/api/**", "/actuator/**")
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .ignoringRequestMatchers(
                                "/api/v1/auth/login", "/api/v1/auth/activate", "/api/v1/setup", "/api/v1/setup/status",
                                "/actuator/**"))
                .cors(Customizer.withDefaults())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/activate", "/api/v1/setup",
                                "/api/v1/setup/status", "/api/v1/csrf", "/actuator/health", "/actuator/info")
                        .permitAll()
                        .requestMatchers("/api/v1/**")
                        .authenticated()
                        .anyRequest()
                        .authenticated())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }

    @Bean
    public SecurityFilterChain spaFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/app/**", "/", "/login", "/setup", "/activate/**", "/assets/**", "/favicon.ico")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable());
        return http.build();
    }

    @Bean
    public AuthenticationEntryPoint authenticationEntryPoint(ObjectMapper objectMapper) {
        return (request, response, authException) ->
                writeProblem(objectMapper, response, ApiErrorCode.UNAUTHENTICATED, "Требуется вход в систему", request.getRequestURI());
    }

    @Bean
    public AccessDeniedHandler accessDeniedHandler(ObjectMapper objectMapper) {
        return (request, response, accessDeniedException) ->
                writeProblem(objectMapper, response, ApiErrorCode.ACCESS_DENIED, "Недостаточно прав для этого действия", request.getRequestURI());
    }

    private void writeProblem(
            ObjectMapper objectMapper, HttpServletResponse response, ApiErrorCode code, String detail, String path)
            throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(URI.create("urn:keepsense:error:" + code.name().toLowerCase().replace('_', '-')));
        problem.setTitle(code == ApiErrorCode.ACCESS_DENIED ? "Доступ запрещён" : "Требуется вход");
        problem.setProperty("code", code.name());
        problem.setProperty("requestId", RequestIdFilter.currentRequestId());
        problem.setProperty("path", path);
        problem.setProperty("timestamp", java.time.Instant.now().toString());
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), Map.of(
                "type", problem.getType().toString(),
                "title", problem.getTitle(),
                "status", problem.getStatus(),
                "detail", detail,
                "code", code.name(),
                "requestId", RequestIdFilter.currentRequestId(),
                "path", path,
                "timestamp", java.time.Instant.now().toString()));
    }

    @Bean
    public org.springframework.web.cors.CorsConfigurationSource corsConfigurationSource() {
        org.springframework.web.cors.CorsConfiguration configuration = new org.springframework.web.cors.CorsConfiguration();
        configuration.setAllowedOrigins(java.util.List.of("http://localhost:5173", "http://127.0.0.1:5173"));
        configuration.setAllowedMethods(java.util.List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(java.util.List.of("*"));
        configuration.setAllowCredentials(true);
        org.springframework.web.cors.UrlBasedCorsConfigurationSource source =
                new org.springframework.web.cors.UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    /** 403 без тела HTML — статус уже приведён к Problem JSON обработчиками выше. */
    @Bean
    public HttpStatus unauthorizedStatus() {
        return HttpStatus.UNAUTHORIZED;
    }
}
