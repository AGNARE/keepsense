package com.keepsense.identity.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.identity.domain.Invitation;
import com.keepsense.identity.domain.User;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.identity.repo.InvitationRepository;
import com.keepsense.identity.repo.UserRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Role;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Вход, приглашения, активация, смена и сброс пароля (раздел 3.6, 3.7). */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration INVITATION_TTL = Duration.ofDays(7);
    private static final Duration RESET_TTL = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final InvitationRepository invitationRepository;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditFacade auditFacade;
    private final AppProperties properties;
    private final OrgFacade orgFacade;

    public AuthService(
            UserRepository userRepository,
            InvitationRepository invitationRepository,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            AuditFacade auditFacade,
            AppProperties properties,
            OrgFacade orgFacade) {
        this.userRepository = userRepository;
        this.invitationRepository = invitationRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.auditFacade = auditFacade;
        this.properties = properties;
        this.orgFacade = orgFacade;
    }

    public AuthPrincipal login(String email, String password) {
        Instant now = Instant.now();
        User user = userRepository.findFirstByEmailIgnoreCase(email.trim()).orElse(null);
        if (user == null) {
            auditFacade.record(null, null, AuditEventType.AUTH_LOGIN_FAILED, "user", null, Map.of("email", email));
            throw new ApiException(ApiErrorCode.UNAUTHENTICATED, "Неверная почта или пароль");
        }
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw new ApiException(ApiErrorCode.ACCOUNT_BLOCKED, "Доступ к учётной записи заблокирован");
        }
        if (user.getStatus() == UserStatus.INVITED) {
            throw new ApiException(ApiErrorCode.UNAUTHENTICATED, "Сначала активируйте приглашение по ссылке");
        }
        if (user.isLocked(now)) {
            throw new ApiException(
                    ApiErrorCode.ACCOUNT_LOCKED,
                    "Слишком много неудачных попыток. Повторите через "
                            + Math.max(1, Duration.between(now, user.getLockedUntil()).toMinutes())
                            + " мин");
        }
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            registerFailure(user);
            throw new ApiException(ApiErrorCode.UNAUTHENTICATED, "Неверная почта или пароль");
        }
        user.setFailedAttempts((short) 0);
        user.setLockedUntil(null);
        user.setLastLoginAt(now);
        userRepository.save(user);
        auditFacade.record(
                user.getOrganizationId(), user.getId(), AuditEventType.AUTH_LOGIN, "user", user.getId().toString(), Map.of());
        return toPrincipal(user);
    }

    private void registerFailure(User user) {
        short attempts = (short) (user.getFailedAttempts() + 1);
        user.setFailedAttempts(attempts);
        if (attempts >= properties.getSecurity().getLoginMaxAttempts()) {
            user.setLockedUntil(Instant.now().plus(properties.getSecurity().getLoginLockDuration()));
            user.setFailedAttempts((short) 0);
        }
        userRepository.save(user);
        auditFacade.record(
                user.getOrganizationId(),
                user.getId(),
                AuditEventType.AUTH_LOGIN_FAILED,
                "user",
                user.getId().toString(),
                Map.of("attempts", attempts));
    }

    public void logout(AuthPrincipal principal) {
        if (principal != null) {
            auditFacade.record(
                    principal.organizationId(),
                    principal.userId(),
                    AuditEventType.AUTH_LOGOUT,
                    "user",
                    principal.userId().toString(),
                    Map.of());
        }
    }

    /** Приглашение: создаёт одноразовый токен (в БД только хеш). Возвращает токен для ссылки. */
    public String issueInvitation(User user, Duration ttl) {
        return issue(user, ttl == null ? INVITATION_TTL : ttl);
    }

    public String issuePasswordReset(User user) {
        return issue(user, RESET_TTL);
    }

    private String issue(User user, Duration ttl) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Invitation invitation = new Invitation();
        invitation.setOrganizationId(user.getOrganizationId());
        invitation.setUserId(user.getId());
        invitation.setTokenHash(hash(rawToken));
        invitation.setExpiresAt(Instant.now().plus(ttl));
        invitationRepository.save(invitation);
        auditFacade.record(
                user.getOrganizationId(),
                user.getId(),
                AuditEventType.USER_INVITED,
                "user",
                user.getId().toString(),
                Map.of("expiresAt", invitation.getExpiresAt().toString()));
        return rawToken;
    }

    /** Активация по ссылке: задаёт пароль и включает учётную запись. */
    public User activate(String token, String newPassword) {
        Invitation invitation = requireInvitation(token);
        User user = userRepository
                .findById(invitation.getUserId())
                .orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
        passwordPolicy.validate(newPassword, user.getEmail());
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts((short) 0);
        user.setLockedUntil(null);
        userRepository.save(user);
        invitation.setUsedAt(Instant.now());
        invitationRepository.save(invitation);
        auditFacade.record(
                user.getOrganizationId(),
                user.getId(),
                AuditEventType.USER_ACTIVATED,
                "user",
                user.getId().toString(),
                Map.of());
        return user;
    }

    private Invitation requireInvitation(String token) {
        if (token == null || token.isBlank()) {
            throw new ApiException(ApiErrorCode.INVALID_TOKEN, "Ссылка недействительна");
        }
        Invitation invitation = invitationRepository
                .findByTokenHash(hash(token.trim()))
                .orElseThrow(() -> new ApiException(ApiErrorCode.INVALID_TOKEN, "Ссылка недействительна"));
        if (!invitation.isUsable(Instant.now())) {
            throw new ApiException(ApiErrorCode.INVALID_TOKEN, "Срок действия ссылки истёк");
        }
        return invitation;
    }

    public void changePassword(AuthPrincipal principal, String currentPassword, String newPassword) {
        User user = userRepository
                .findById(principal.userId())
                .orElseThrow(() -> ApiException.notFound("Пользователь не найден"));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw ApiException.validation("currentPassword", "Текущий пароль указан неверно");
        }
        passwordPolicy.validate(newPassword, user.getEmail());
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        auditFacade.record(
                user.getOrganizationId(),
                user.getId(),
                AuditEventType.AUTH_PASSWORD_CHANGED,
                "user",
                user.getId().toString(),
                Map.of());
    }

    /** Установить пароль при bootstrap (первый запуск). Политика проверяется отдельно. */
    public void setInitialPassword(User user, String password) {
        passwordPolicy.validate(password, user.getEmail());
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts((short) 0);
        userRepository.save(user);
    }

    public AuthPrincipal toPrincipal(User user) {
        OrgFacade.EmployeeInfo employee = orgFacade
                .findEmployee(user.getOrganizationId(), user.getEmployeeId())
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
        return new AuthPrincipal(
                user.getId(),
                user.getEmployeeId(),
                user.getOrganizationId(),
                user.getEmail(),
                employee.fullName(),
                user.getRole());
    }

    public User createUser(UUID organizationId, UUID employeeId, String email, Role role) {
        User user = new User();
        user.setOrganizationId(organizationId);
        user.setEmployeeId(employeeId);
        user.setEmail(email.trim().toLowerCase());
        user.setRole(role);
        user.setStatus(UserStatus.INVITED);
        return userRepository.save(user);
    }

    public static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public void logPasswordReset(User user) {
        auditFacade.record(
                user.getOrganizationId(),
                user.getId(),
                AuditEventType.AUTH_PASSWORD_RESET,
                "user",
                user.getId().toString(),
                Map.of());
        log.info("Пароль сброшен для пользователя {}", user.getId());
    }
}
