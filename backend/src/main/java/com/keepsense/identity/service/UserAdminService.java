package com.keepsense.identity.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.identity.domain.User;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.identity.repo.UserRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Единственный путь создания и сопровождения пользователей (раздел 3.6). */
@Service
@Transactional
public class UserAdminService {

    private final UserRepository userRepository;
    private final OrgFacade orgFacade;
    private final AuthService authService;
    private final AuditFacade auditFacade;
    private final org.springframework.context.ApplicationEventPublisher events;

    public UserAdminService(
            UserRepository userRepository,
            OrgFacade orgFacade,
            AuthService authService,
            AuditFacade auditFacade,
            org.springframework.context.ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.orgFacade = orgFacade;
        this.authService = authService;
        this.auditFacade = auditFacade;
        this.events = events;
    }

    public record InviteCommand(
            String fullName,
            String email,
            Role role,
            UUID managerId,
            UUID departmentId,
            String position,
            com.keepsense.org.domain.Grade grade,
            java.math.BigDecimal salary,
            java.time.LocalDate hireDate) {}

    public record InviteResult(UUID userId, UUID employeeId, String activationPath) {}

    public record UserView(
            UUID id,
            UUID employeeId,
            String fullName,
            String email,
            String role,
            String status,
            Instant lastLoginAt) {}

    public InviteResult invite(UUID organizationId, InviteCommand command, UUID actorUserId) {
        if (command.email() == null || command.email().isBlank()) {
            throw ApiException.validation("email", "Укажите e-mail");
        }
        String email = command.email().trim().toLowerCase();
        userRepository
                .findByOrganizationIdAndEmailIgnoreCase(organizationId, email)
                .ifPresent(existing -> {
                    throw ApiException.validation("email", "Пользователь с такой почтой уже существует");
                });
        if (command.role() == null) {
            throw ApiException.validation("role", "Выберите роль");
        }
        UUID managerId = command.managerId();
        if (managerId == null && (command.role() == Role.EMPLOYEE || command.role() == Role.MANAGER)) {
            if (!orgFacade.activeEmployees(organizationId).isEmpty()) {
                throw ApiException.validation("managerId", "Для этой роли руководитель обязателен");
            }
        }
        var employee = orgFacade.createEmployee(
                organizationId,
                new OrgFacade.CreateEmployeeCommand(
                        command.fullName(),
                        email,
                        command.departmentId(),
                        command.position(),
                        command.grade(),
                        managerId,
                        command.hireDate(),
                        command.salary(),
                        null));
        User user = authService.createUser(organizationId, employee.id(), email, command.role());
        String token = authService.issueInvitation(user, null);
        auditFacade.record(
                organizationId,
                actorUserId,
                AuditEventType.USER_INVITED,
                "user",
                user.getId().toString(),
                Map.of("role", command.role().name(), "email", email));
        String activationPath = "/app/activate/" + token;
        events.publishEvent(new Events.UserInvited(organizationId, user.getId(), employee.id(), activationPath));
        return new InviteResult(user.getId(), employee.id(), activationPath);
    }

    @Transactional(readOnly = true)
    public List<UserView> list(UUID organizationId) {
        return userRepository.findByOrganizationIdOrderByEmailAsc(organizationId).stream()
                .map(user -> {
                    var employee = orgFacade.findEmployee(organizationId, user.getEmployeeId());
                    return new UserView(
                            user.getId(),
                            user.getEmployeeId(),
                            employee.map(OrgFacade.EmployeeInfo::fullName).orElse(user.getEmail()),
                            user.getEmail(),
                            user.getRole().name(),
                            user.getStatus().name(),
                            user.getLastLoginAt());
                })
                .toList();
    }

    public void block(UUID organizationId, UUID userId, UUID actorUserId) {
        User user = requireUser(organizationId, userId);
        if (user.getId().equals(actorUserId)) {
            throw new ApiException(ApiErrorCode.SELF_ACTION_FORBIDDEN, "Нельзя заблокировать самого себя");
        }
        assertNotLastAdmin(organizationId, user);
        user.setStatus(UserStatus.BLOCKED);
        userRepository.save(user);
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.USER_BLOCKED, "user", userId.toString(), Map.of());
    }

    public void unblock(UUID organizationId, UUID userId, UUID actorUserId) {
        User user = requireUser(organizationId, userId);
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts((short) 0);
        user.setLockedUntil(null);
        userRepository.save(user);
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.USER_UNBLOCKED, "user", userId.toString(), Map.of());
    }

    public void changeRole(UUID organizationId, UUID userId, Role role, UUID actorUserId) {
        User user = requireUser(organizationId, userId);
        if (user.getRole() == Role.OWNER || role == Role.OWNER) {
            if (!user.getId().equals(actorUserId) && user.getRole() == Role.OWNER) {
                throw new ApiException(ApiErrorCode.LAST_ADMIN, "Сменить роль владельца может только владелец");
            }
        }
        if (user.getRole() != role) {
            assertNotLastAdmin(organizationId, user);
        }
        user.setRole(role);
        userRepository.save(user);
        auditFacade.record(
                organizationId,
                actorUserId,
                AuditEventType.USER_ROLE_CHANGED,
                "user",
                userId.toString(),
                Map.of("role", role.name()));
    }

    public String resetPassword(UUID organizationId, UUID userId, UUID actorUserId) {
        User user = requireUser(organizationId, userId);
        String token = authService.issuePasswordReset(user);
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.AUTH_PASSWORD_RESET, "user", userId.toString(), Map.of());
        return "/app/activate/" + token;
    }

    private void assertNotLastAdmin(UUID organizationId, User user) {
        if (user.getRole() != Role.HR && user.getRole() != Role.OWNER) {
            return;
        }
        long remaining = userRepository.countByOrganizationIdAndRoleAndStatusAndIdNot(
                organizationId, user.getRole(), UserStatus.ACTIVE, user.getId());
        if (remaining == 0) {
            throw new ApiException(
                    ApiErrorCode.LAST_ADMIN, "Нельзя оставить организацию без активного администратора");
        }
    }

    private User requireUser(UUID organizationId, UUID userId) {
        return userRepository
                .findByIdAndOrganizationId(userId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
    }

    public AuthPrincipal principalOf(User user) {
        return authService.toPrincipal(user);
    }
}
