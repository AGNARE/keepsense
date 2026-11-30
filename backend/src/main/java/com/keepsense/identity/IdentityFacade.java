package com.keepsense.identity;

import com.keepsense.identity.domain.UserStatus;
import com.keepsense.shared.security.Role;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code identity} для других модулей (правило 2 раздела 6.3).
 *
 * <p>Нужен там, где чужие модули должны знать пользователей, а не сущности: согласование действий
 * (кто может утверждать — BR-ACT-3…6), имена в карточках, блокировка учётной записи при уходе (FR-OUT-1).
 */
public interface IdentityFacade {

    record UserInfo(UUID userId, UUID employeeId, String email, Role role, UserStatus status) {}

    /** Все учётные записи организации. */
    List<UserInfo> users(UUID organizationId);

    /** Учётные записи по набору id (порядок не гарантируется). */
    List<UserInfo> usersByIds(UUID organizationId, Collection<UUID> userIds);

    Optional<UserInfo> user(UUID organizationId, UUID userId);

    Optional<UserInfo> userByEmployee(UUID organizationId, UUID employeeId);

    /** Активные (статус ACTIVE) учётные записи с ролью — кандидаты в утверждающие. */
    List<UserInfo> activeUsersByRole(UUID organizationId, Role role);

    /** Есть ли активный пользователь этой роли, кроме указанного (BR-ACT-5, BR-ACT-6). */
    boolean hasOtherActiveUserWithRole(UUID organizationId, Role role, UUID exceptUserId);

    /**
     * Блокировка учётной записи сотрудника при фиксации ухода (FR-OUT-1): статус BLOCKED и удаление серверных
     * сессий, чтобы уже открытая вкладка не продолжала работать.
     *
     * @return {@code true}, если учётная запись была найдена и заблокирована
     */
    boolean blockByEmployee(UUID organizationId, UUID employeeId, UUID actorUserId);
}