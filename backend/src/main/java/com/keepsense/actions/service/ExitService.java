package com.keepsense.actions.service;

import com.keepsense.actions.api.ExitRequest;
import com.keepsense.actions.api.ExitResponse;
import com.keepsense.actions.domain.ActionEventType;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ExitEvent;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.repo.ExitEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.risk.RiskFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Фиксация ухода сотрудника (FR-OUT-1): статус LEFT, блокировка учётной записи, закрытие открытых действий
 * как CANCELLED и запись {@code exit_event} с уровнем риска за 90 дней до ухода (для оценки модели, FR-OUT-3).
 */
@Service
@Transactional
public class ExitService {

    private final ExitEventRepository exitEvents;
    private final HrActionRepository actions;
    private final ActionEventWriter eventWriter;
    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final RiskFacade riskFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final AuditFacade auditFacade;
    private final ApplicationEventPublisher publisher;

    public ExitService(
            ExitEventRepository exitEvents,
            HrActionRepository actions,
            ActionEventWriter eventWriter,
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            RiskFacade riskFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            AuditFacade auditFacade,
            ApplicationEventPublisher publisher) {
        this.exitEvents = exitEvents;
        this.actions = actions;
        this.eventWriter = eventWriter;
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.riskFacade = riskFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.auditFacade = auditFacade;
        this.publisher = publisher;
    }

    public ExitResponse record(UUID employeeId, ExitRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        OrgFacade.EmployeeInfo employee = orgFacade
                .findEmployee(organizationId, employeeId)
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.EXIT_RECORD);
        LocalDate today = LocalDate.now(zone(organizationId));
        LocalDate leftAt = request.leftAt() == null ? today : request.leftAt();
        if (leftAt.isAfter(today)) {
            throw ApiException.validation("leftAt", "Дата ухода не может быть в будущем");
        }
        if (employee.status() == EmployeeStatus.LEFT || exitEvents.existsByOrganizationIdAndEmployeeId(organizationId, employeeId)) {
            throw new ApiException(ApiErrorCode.INVALID_TRANSITION, "Уход по этому сотруднику уже зафиксирован");
        }

        String riskLevel90d = riskLevel90dBefore(organizationId, employeeId, leftAt);
        int cancelled = cancelOpenActions(organizationId, employeeId, principal, leftAt);
        boolean blocked = identityFacade.blockByEmployee(organizationId, employeeId, principal.userId());
        orgFacade.markLeft(organizationId, employeeId, leftAt);

        ExitEvent event = new ExitEvent();
        event.setOrganizationId(organizationId);
        event.setEmployeeId(employeeId);
        event.setLeftAt(leftAt);
        event.setType(request.type());
        event.setReasonCategory(request.reasonCategory());
        event.setComment(request.comment());
        event.setRiskLevel90dBefore(riskLevel90d);
        ExitEvent saved = exitEvents.save(event);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("leftAt", leftAt.toString());
        details.put("type", request.type().name());
        details.put("riskLevel90dBefore", riskLevel90d == null ? "" : riskLevel90d);
        details.put("cancelledActions", cancelled);
        details.put("accountBlocked", blocked);
        auditFacade.record(
                organizationId,
                principal.userId(),
                AuditEventType.EMPLOYEE_EXIT_RECORDED,
                "employee",
                employeeId.toString(),
                details);
        publisher.publishEvent(new Events.EmployeeChanged(organizationId, java.util.Set.of(employeeId)));
        return new ExitResponse(saved.getId(), employeeId, leftAt, riskLevel90d, cancelled, blocked);
    }

    private int cancelOpenActions(UUID organizationId, UUID employeeId, AuthPrincipal principal, LocalDate leftAt) {
        List<HrAction> open = actions.findByOrganizationIdAndEmployeeIdAndStatusIn(
                organizationId, employeeId, List.of(ActionStatus.PROPOSED, ActionStatus.APPROVED));
        int cancelled = 0;
        for (HrAction action : open) {
            ActionStatus from = action.getStatus();
            action.setStatus(ActionStatus.CANCELLED);
            actions.save(action);
            eventWriter.write(
                    action,
                    ActionEventType.CANCELLED,
                    principal.userId(),
                    from,
                    ActionStatus.CANCELLED,
                    Map.of("reason", "EMPLOYEE_LEFT", "leftAt", leftAt.toString()));
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("from", from.name());
            details.put("to", ActionStatus.CANCELLED.name());
            details.put("reason", "EMPLOYEE_LEFT");
            auditFacade.record(
                    organizationId,
                    principal.userId(),
                    AuditEventType.ACTION_STATUS_CHANGED,
                    "action",
                    action.getId().toString(),
                    details);
            cancelled++;
        }
        return cancelled;
    }

    /** Ближайший к «за 90 дней до ухода» снимок риска (5.10, FR-OUT-3). */
    private String riskLevel90dBefore(UUID organizationId, UUID employeeId, LocalDate leftAt) {
        ZoneId zone = zone(organizationId);
        Instant target = leftAt.minusDays(90).atStartOfDay(zone).toInstant();
        Instant upperBound = leftAt.plusDays(1).atStartOfDay(zone).toInstant();
        RiskFacade.RiskView best = null;
        long bestDistance = Long.MAX_VALUE;
        for (RiskFacade.RiskView view : riskFacade.history(organizationId, employeeId, 90)) {
            if (view.computedAt() == null || view.computedAt().isAfter(upperBound)) {
                continue;
            }
            long distance = Math.abs(Duration.between(target, view.computedAt()).toMillis());
            if (distance < bestDistance) {
                best = view;
                bestDistance = distance;
            }
        }
        return best == null || best.level() == null ? null : best.level().name();
    }

    private ZoneId zone(UUID organizationId) {
        return ZoneId.of(orgFacade.organization(organizationId).timezone());
    }
}