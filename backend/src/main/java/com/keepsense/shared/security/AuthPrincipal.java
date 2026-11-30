package com.keepsense.shared.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Аутентифицированный пользователь, хранимый в сессии. Содержит только то, что нужно для авторизации. */
public record AuthPrincipal(
        UUID userId, UUID employeeId, UUID organizationId, String email, String fullName, Role role)
        implements java.security.Principal, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Override
    public String getName() {
        return email;
    }

    public Collection<GrantedAuthority> authorities() {
        List<GrantedAuthority> authorities = new java.util.ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        for (Permission permission : role.permissions().keySet()) {
            authorities.add(new SimpleGrantedAuthority(permission.code()));
        }
        return authorities;
    }
}
