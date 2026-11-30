package com.keepsense.actions.service;

import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.ApprovalKind;
import com.keepsense.actions.domain.ApprovalPolicy;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Согласование действий (ТЗ 5.8). Считает маршрут по {@link ApprovalPolicy}, находит конкретного утверждающего
 * для уведомлений и проверяет право принять решение.
 */
@Service
@Transactional(readOnly = true)
public class ApprovalService {

    private final IdentityFacade identityFacade;
    private final SettingsFacade settingsFacade;
    private final ApprovalPolicy policy = ApprovalPolicy.INSTANCE;

    public ApprovalService(IdentityFacade identityFacade, SettingsFacade settingsFacade) {
        this.identityFacade = identityFacade;
        this.settingsFacade = settingsFacade;
    }

    /** Маршрут для нового предложения. */
    public ApprovalPolicy.Route route(
            UUID organizationId, ActionType type, BigDecimal amount, Role authorRole, UUID authorUserId) {
        SettingsFacade.RewardSettings rewards = settingsFacade.rewards(organizationId);
        return policy.route(new ApprovalPolicy.Context(
                type,
                amount,
                authorRole,
                identityFacade.hasOtherActiveUserWithRole(organizationId, Role.HR, authorUserId),
                identityFacade.hasOtherActiveUserWithRole(organizationId, Role.OWNER, authorUserId),
                rewards.hrApprovalLimit()));
    }

    /** Маршрут для уже созданного действия: роль автора берётся из учётной записи. */
    public ApprovalPolicy.Route routeFor(UUID organizationId, HrAction action) {
        Role authorRole = identityFacade
                .user(organizationId, action.getProposedBy())
                .map(IdentityFacade.UserInfo::role)
                .orElse(Role.OWNER);
        return route(organizationId, action.getType(), action.getAmount(), authorRole, action.getProposedBy());
    }

    /** Конкретный утверждающий для напоминаний SLA (FR-ACT-9). Для самоутверждения — сам автор. */
    public Optional<UUID> approverUserId(
            UUID organizationId, ApprovalPolicy.Route route, UUID authorUserId) {
        if (route.kind() == ApprovalKind.AUTO_APPROVED) {
            return Optional.empty();
        }
        if (route.kind() == ApprovalKind.SELF_APPROVED) {
            return Optional.of(authorUserId);
        }
        Role role = route.requiredRole();
        return identityFacade.activeUsersByRole(organizationId, role).stream()
                .map(IdentityFacade.UserInfo::userId)
                .filter(userId -> !userId.equals(authorUserId))
                .findFirst();
    }

    /** Может ли пользователь принять решение по маршруту (без исключений). */
    public boolean canDecide(HrAction action, ApprovalPolicy.Route route, AuthPrincipal actor) {
        return policy.canDecide(route, actor.role(), action.getProposedBy().equals(actor.userId()));
    }

    /**
     * Проверка права принять решение: автор не утверждает своё (BR-ACT-1), роль должна соответствовать маршруту,
     * а самоутверждение доступно только единственному владельцу (BR-ACT-6).
     */
    public void assertCanDecide(HrAction action, ApprovalPolicy.Route route, AuthPrincipal actor) {
        boolean isAuthor = action.getProposedBy().equals(actor.userId());
        if (route.kind() == ApprovalKind.SELF_APPROVED) {
            if (!isAuthor || actor.role() != Role.OWNER) {
                throw ApiException.accessDenied("Самоутверждение доступно только единственному владельцу организации");
            }
            return;
        }
        if (isAuthor) {
            throw new ApiException(
                    ApiErrorCode.SELF_ACTION_FORBIDDEN,
                    "Автор предложения не может утверждать своё действие (BR-ACT-1)");
        }
        if (!policy.canDecide(route, actor.role(), false)) {
            throw ApiException.accessDenied("Утверждать это действие может " + roleTitle(route.requiredRole()));
        }
    }

    /** Текст правила для журнала и подсказки интерфейсу. */
    public String ruleTitle(ApprovalPolicy.Route route) {
        return switch (route.kind()) {
            case AUTO_APPROVED -> "Мера без денег утверждается автоматически (BR-ACT-2)";
            case HR -> "Утверждает HR (" + route.rule() + ")";
            case OWNER -> "Утверждает владелец (" + route.rule() + ")";
            case SELF_APPROVED -> "Единственный владелец утверждает сам с комментарием (BR-ACT-6)";
        };
    }

    private String roleTitle(Role role) {
        return role == Role.HR ? "HR" : "владелец";
    }
}