package com.keepsense.identity.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.identity.domain.User;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.identity.repo.UserRepository;
import com.keepsense.shared.security.Role;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link IdentityFacade}: тонкий слой над {@code users}, без бизнес-логики приглашений. */
@Service
@Transactional(readOnly = true)
public class IdentityFacadeImpl implements IdentityFacade {

    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;

    public IdentityFacadeImpl(UserRepository userRepository, JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<UserInfo> users(UUID organizationId) {
        return userRepository.findByOrganizationIdOrderByEmailAsc(organizationId).stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public List<UserInfo> usersByIds(UUID organizationId, Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return userRepository.findAllById(userIds).stream()
                .filter(user -> user.getOrganizationId().equals(organizationId))
                .map(this::toInfo)
                .toList();
    }

    @Override
    public Optional<UserInfo> user(UUID organizationId, UUID userId) {
        return userRepository.findByIdAndOrganizationId(userId, organizationId).map(this::toInfo);
    }

    @Override
    public Optional<UserInfo> userByEmployee(UUID organizationId, UUID employeeId) {
        return userRepository.findByEmployeeId(employeeId).filter(user -> user.getOrganizationId().equals(organizationId)).map(this::toInfo);
    }

    @Override
    public List<UserInfo> activeUsersByRole(UUID organizationId, Role role) {
        return userRepository.findByOrganizationIdAndRoleInAndStatus(organizationId, List.of(role), UserStatus.ACTIVE).stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public boolean hasOtherActiveUserWithRole(UUID organizationId, Role role, UUID exceptUserId) {
        if (role == null) {
            return false;
        }
        long count = exceptUserId == null
                ? userRepository.countByOrganizationIdAndRoleInAndStatus(organizationId, List.of(role), UserStatus.ACTIVE)
                : userRepository.countByOrganizationIdAndRoleAndStatusAndIdNot(
                        organizationId, role, UserStatus.ACTIVE, exceptUserId);
        return count > 0;
    }

    @Override
    @Transactional
    public boolean blockByEmployee(UUID organizationId, UUID employeeId, UUID actorUserId) {
        Optional<User> found = userRepository.findByEmployeeId(employeeId)
                .filter(user -> user.getOrganizationId().equals(organizationId));
        if (found.isEmpty()) {
            return false;
        }
        User user = found.get();
        // Ушедший сотрудник блокируется без проверки «последний администратор»: учётка больше не нужна,
        // а роль владельца при необходимости передаётся отдельно (раздел 3.6).
        user.setStatus(UserStatus.BLOCKED);
        userRepository.save(user);
        // Уже открытые сессии не должны продолжать работать: Spring Session хранит их в spring_session.
        jdbcTemplate.update("delete from spring_session where principal_name = ?", user.getEmail());
        return true;
    }

    private UserInfo toInfo(User user) {
        return new UserInfo(user.getId(), user.getEmployeeId(), user.getEmail(), user.getRole(), user.getStatus());
    }
}