package com.keepsense.identity.api;

import java.util.List;
import java.util.Map;

/** Контракт {@code GET /api/v1/me} (раздел 8.8): клиент строит меню только из permissions. */
public record MeResponse(
        UserView user,
        OrganizationView organization,
        List<PermissionView> permissions,
        FeaturesView features,
        Map<String, Long> queueCounts) {

    public record UserView(java.util.UUID id, String fullName, String role, java.util.UUID employeeId, String email) {}

    public record OrganizationView(String name, String currency, String timezone) {}

    public record PermissionView(String code, String scope) {}

    public record FeaturesView(boolean demo, boolean mailEnabled) {}
}
