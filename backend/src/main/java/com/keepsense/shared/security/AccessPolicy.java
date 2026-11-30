package com.keepsense.shared.security;

import java.util.Set;
import java.util.UUID;

/**
 * Единое правило видимости (раздел 3.3 ТЗ). Интерфейс живёт в {@code shared}, реализация — в модуле {@code identity}
 * (решение D-011): это позволяет любому модулю применять одну и ту же политику без циклических зависимостей.
 */
public interface AccessPolicy {

    /** Текущий пользователь с правами и областью видимости. */
    CurrentUser currentUser();

    /** Множество сотрудников, доступных пользователю для указанного permission (ALL/TEAM/SELF). */
    Set<UUID> visibleEmployeeIds(Permission permission);

    /** 403, если сотрудник вне области видимости permission. */
    void assertCanAccessEmployee(UUID employeeId, Permission permission);

    boolean has(Permission permission);

    Role.Scope scopeOf(Permission permission);

    /** Доступ к проекту: просмотр/участие или управление (FR-PRJ-7). */
    boolean canAccessProject(UUID projectId, ProjectAccess level);

    /** Доступ текущего пользователя к сотруднику без исключения. */
    boolean canAccessEmployee(UUID employeeId, Permission permission);

    record CurrentUser(
            UUID userId,
            UUID employeeId,
            UUID organizationId,
            String email,
            String fullName,
            Role role,
            java.util.Map<Permission, Role.Scope> permissions) {}
}
