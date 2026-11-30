package com.keepsense.identity.api;

import com.keepsense.identity.domain.User;
import com.keepsense.identity.service.AuthService;
import com.keepsense.identity.service.MeService;
import com.keepsense.identity.service.SessionService;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Вход/выход/активация/смена пароля (раздел 8.1). */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final SessionService sessionService;
    private final MeService meService;
    private final CurrentUserProvider currentUserProvider;

    public AuthController(
            AuthService authService,
            SessionService sessionService,
            MeService meService,
            CurrentUserProvider currentUserProvider) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.meService = meService;
        this.currentUserProvider = currentUserProvider;
    }

    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}

    public record ActivateRequest(@NotBlank String token, @NotBlank @Size(min = 10) String password) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword, @NotBlank @Size(min = 10) String newPassword) {}

    @PostMapping("/login")
    public MeResponse login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse response) {
        AuthPrincipal principal = authService.login(request.email(), request.password());
        sessionService.authenticate(principal, httpRequest, response);
        return meService.build(principal);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        currentUserProvider.optional().ifPresent(authService::logout);
        sessionService.invalidate(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/activate")
    public ResponseEntity<Void> activate(@Valid @RequestBody ActivateRequest request) {
        authService.activate(request.token(), request.password());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password/change")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(currentUserProvider.require(), request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** Сброс пароля инициирует HR — см. {@code POST /api/v1/users/{id}/reset-password}. */
}
