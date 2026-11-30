package com.keepsense.identity.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.shared.config.CacheConfig;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.ProjectAccess;
import com.keepsense.shared.security.ProjectAccessPort;
import com.keepsense.shared.security.Role;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Единственная реализация политики доступа (раздел 3.3). Все модули обязаны спрашивать её, а не проверять роли
 * вручную. Состав команды кешируется и инвалидируется при изменении оргструктуры (п. 6).
 */
@Service
public class AccessPolicyImpl implements AccessPolicy {

    private static final Set<UUID> NO_IDS = Set.of();

    private final CurrentUserProvider currentUserProvider;
    private final OrgFacade orgFacade;
    private final Cache teamCache;
    private final ObjectProvider<ProjectAccessPort> projectAccessPort;

    public AccessPolicyImpl(
            CurrentUserProvider currentUserProvider,
            OrgFacade orgFacade,
            CacheManager cacheManager,
            ObjectProvider<ProjectAccessPort> projectAccessPort) {
        this.currentUserProvider = currentUserProvider;
        this.orgFacade = orgFacade;
        this.teamCache = cacheManager.getCache(CacheConfig.TEAM_IDS);
        this.projectAccessPort = projectAccessPort;
    }

    @Override
    public CurrentUser currentUser() {
        AuthPrincipal principal = currentUserProvider.require();
        return new CurrentUser(
                principal.userId(),
                principal.employeeId(),
                principal.organizationId(),
                principal.email(),
                principal.fullName(),
                principal.role(),
                principal.role().permissions());
    }

    @Override
    public boolean has(Permission permission) {
        return currentUserProvider.require().role().has(permission);
    }

    @Override
    public Role.Scope scopeOf(Permission permission) {
        return currentUserProvider.require().role().scopeOf(permission);
    }

    @Override
    public Set<UUID> visibleEmployeeIds(Permission permission) {
        AuthPrincipal principal = currentUserProvider.require();
        Role.Scope scope = principal.role().scopeOf(permission);
        if (scope == null) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "Недостаточно прав для этого действия");
        }
        return switch (scope) {
            case ALL -> new HashSet<>(orgFacade.activeEmployeeIds(principal.organizationId()));
            case TEAM -> teamIds(principal);
            case SELF -> Set.of(principal.employeeId());
        };
    }

    @SuppressWarnings("unchecked")
    private Set<UUID> teamIds(AuthPrincipal principal) {
        String key = principal.organizationId() + ":" + principal.employeeId();
        if (teamCache == null) {
            return computeTeamIds(principal);
        }
        Cache.ValueWrapper wrapper = teamCache.get(key);
        if (wrapper != null && wrapper.get() instanceof Set<?> cached) {
            return (Set<UUID>) cached;
        }
        Set<UUID> computed = computeTeamIds(principal);
        teamCache.put(key, computed);
        return computed;
    }

    private Set<UUID> computeTeamIds(AuthPrincipal principal) {
        Set<UUID> ids = new HashSet<>(orgFacade.subordinateIds(principal.organizationId(), principal.employeeId()));
        ids.add(principal.employeeId());
        return ids;
    }

    @Override
    public void assertCanAccessEmployee(UUID employeeId, Permission permission) {
        if (!canAccessEmployee(employeeId, permission)) {
            throw new ApiException(ApiErrorCode.ACCESS_DENIED, "Нет доступа к этому сотруднику");
        }
    }

    @Override
    public boolean canAccessEmployee(UUID employeeId, Permission permission) {
        if (employeeId == null) {
            return false;
        }
        AuthPrincipal principal = currentUserProvider.require();
        Role.Scope scope = principal.role().scopeOf(permission);
        if (scope == null) {
            return false;
        }
        return switch (scope) {
            case ALL -> true;
            case TEAM -> teamIds(principal).contains(employeeId);
            case SELF -> principal.employeeId().equals(employeeId);
        };
    }

    @Override
    public boolean canAccessProject(UUID projectId, ProjectAccess level) {
        AuthPrincipal principal = currentUserProvider.require();
        ProjectAccessPort port = projectAccessPort.getIfAvailable();
        if (port == null) {
            return false;
        }
        return switch (principal.role()) {
            case HR -> true;
            case OWNER -> false;
            case MANAGER -> {
                boolean owner = port.isOwner(principal.employeeId(), projectId);
                boolean teamMember = port.hasAnyMember(projectId, teamIds(principal));
                yield owner || teamMember;
            }
            case EMPLOYEE -> level == ProjectAccess.VIEW
                    && (port.isMember(principal.employeeId(), projectId)
                            || port.isOwner(principal.employeeId(), projectId));
        };
    }

    /** Смена руководителя инвалидирует кеш команд (FR-ORG-3, раздел 3.3 п. 6). */
    @EventListener
    public void onEmployeeChanged(Events.EmployeeChanged event) {
        if (teamCache != null) {
            teamCache.clear();
        }
    }

    /** Для диагностики в /me: карта permission → scope. */
    public Map<Permission, Role.Scope> permissions() {
        return currentUserProvider.require().role().permissions();
    }
}
