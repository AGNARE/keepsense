package com.keepsense.shared.security;

import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Доступ к текущему пользователю. Единственный источник — SecurityContext (никаких ThreadLocal-контекстов). */
@Component
public class CurrentUserProvider {

    public Optional<AuthPrincipal> optional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthPrincipal authPrincipal) {
            return Optional.of(authPrincipal);
        }
        return Optional.empty();
    }

    public AuthPrincipal require() {
        return optional().orElseThrow(() -> new ApiException(ApiErrorCode.UNAUTHENTICATED, "Требуется вход в систему"));
    }

    public UUID requireOrganizationId() {
        return require().organizationId();
    }

    public UUID requireEmployeeId() {
        return require().employeeId();
    }

    public UUID requireUserId() {
        return require().userId();
    }
}
