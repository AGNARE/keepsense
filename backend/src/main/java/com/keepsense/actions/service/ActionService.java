package com.keepsense.actions.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.keepsense.actions.api.ActionDetailDto;
import com.keepsense.actions.api.ActionDto;

import com.keepsense.actions.api.CancelRequest;
import com.keepsense.actions.api.CreateActionRequest;
import com.keepsense.actions.api.DoneRequest;
import com.keepsense.actions.domain.ActionEventType;
import com.keepsense.actions.domain.ActionOutcome;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionTransitions;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.ApprovalPolicy;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.HrActionEvent;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.repo.HrActionEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.risk.RiskFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.ports.NotificationPort;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.Role;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import com.keepsense.signals.SignalsFacade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Действия HR (ТЗ 4.8): создание с основанием и защитой от дублей, согласование по политике 5.8,
 * исполнение с итогом, журнал изменений и уведомления.
 *
 * <p>Сумма премии всегда считается сервером (BR-ACT-4), видимость полей — по области видимости
 * {@code action.read} (FR-ACT-11): руководитель не видит суммы, сотрудник — только свои поощрения.
 */
@Service
@Transactional
public class ActionService {

    private static final Logger log = LoggerFactory.getLogger(ActionService.class);

    private static final List<ActionStatus> ACTIVE_STATUSES = List.of(ActionStatus.PROPOSED, ActionStatus.APPROVED);
    private static final List<ActionStatus> BONUS_VISIBLE_STATUSES =
            List.of(ActionStatus.APPROVED, ActionStatus.DONE);

    /** Результат создания: карточка и признак повторного ответа по Idempotency-Key. */
    public record CreateResult(ActionDetailDto detail, boolean replayed) {}

    private final HrActionRepository actions;
    private final HrActionEventRepository events;
    private final ActionTypesService actionTypes;
    private final ApprovalService approvalService;
    private final RewardService rewardService;
    private final BudgetService budgetService;
    private final IdempotencyService idempotency;
    private final ActionMapper mapper;
    private final ActionEventWriter eventWriter;
    private final OrgFacade orgFacade;
    private final RiskFacade riskFacade;
    private final SignalsFacade signalsFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final AuditFacade auditFacade;
    private final ApplicationEventPublisher publisher;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<NotificationPort> notifications;
    private final com.keepsense.identity.IdentityFacade identityFacade;

    public ActionService(
            HrActionRepository actions,
            HrActionEventRepository events,
            ActionTypesService actionTypes,
            ApprovalService approvalService,
            RewardService rewardService,
            BudgetService budgetService,
            IdempotencyService idempotency,
            ActionMapper mapper,
            ActionEventWriter eventWriter,
            OrgFacade orgFacade,
            RiskFacade riskFacade,
            SignalsFacade signalsFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            AuditFacade auditFacade,
            ApplicationEventPublisher publisher,
            ObjectMapper objectMapper,
            ObjectProvider<NotificationPort> notifications,
            com.keepsense.identity.IdentityFacade identityFacade) {
        this.actions = actions;

        this.events = events;
        this.actionTypes = actionTypes;
        this.approvalService = approvalService;
        this.rewardService = rewardService;
        this.budgetService = budgetService;
        this.idempotency = idempotency;
        this.mapper = mapper;
        this.eventWriter = eventWriter;
        this.orgFacade = orgFacade;
        this.riskFacade = riskFacade;
        this.signalsFacade = signalsFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.auditFacade = auditFacade;
        this.publisher = publisher;
        this.objectMapper = objectMapper;
        this.notifications = notifications;
        this.identityFacade = identityFacade;
    }

    @Transactional(readOnly = true)
    public PageResponse<ActionDto> list(
            String tab,
            ActionStatus status,
            ActionType type,
            UUID employeeId,
            UUID responsibleId,
            boolean mine,
            Integer page,
            Integer size,
            String sort) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        Role.Scope scope = accessPolicy.scopeOf(Permission.ACTION_READ);
        boolean employeeView = scope == Role.Scope.SELF;
        boolean restricted = scope != Role.Scope.ALL;
        Set<UUID> visible = restricted ? accessPolicy.visibleEmployeeIds(Permission.ACTION_READ) : Set.of();
        int pageSize = size == null || size <= 0 ? PageQuery.DEFAULT_SIZE : Math.min(size, PageQuery.MAX_SIZE);
        if (restricted && visible.isEmpty()) {
            return PageResponse.empty(pageSize);
        }
        boolean overdue = status == null && "overdue".equalsIgnoreCase(tab);
        List<ActionStatus> statuses = statusesFor(tab, status);
        boolean anyStatus = statuses == null;
        PageQuery pageQuery = PageQuery.of(page, size, sort, Sort.by(Sort.Direction.DESC, "createdAt"));
        LocalDate today = today(organizationId);
        Page<HrAction> result = actions.search(
                organizationId,
                restricted,
                restricted ? visible : List.of(principal.employeeId()),
                employeeId,
                responsibleId,
                type,
                anyStatus,
                anyStatus ? List.of(ActionStatus.PROPOSED) : statuses,
                mine,
                principal.userId(),
                principal.employeeId(),
                employeeView,
                ActionType.BONUS,
                BONUS_VISIBLE_STATUSES,
                overdue,
                ActionStatus.APPROVED,
                today,
                pageQuery.toPageable());
        List<ActionDto> items = mapper.toDtos(result.getContent(), viewFor(scope), today);
        return PageResponse.of(items, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ActionDetailDto get(UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        HrAction action = require(organizationId, id);
        Role.Scope scope = accessPolicy.scopeOf(Permission.ACTION_READ);
        assertVisible(action, scope, principal);
        return detail(action, scope);
    }

    public CreateResult create(CreateActionRequest request, String idempotencyKey) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (key != null) {
            Optional<UUID> replay = idempotency.claim(organizationId, principal.userId(), key);
            if (replay.isPresent()) {
                return new CreateResult(get(replay.get()), true);
            }
        }
        try {
            ActionDetailDto created = createInternal(organizationId, principal, request);
            if (key != null) {
                idempotency.complete(organizationId, principal.userId(), key, created.action().id());
            }
            return new CreateResult(created, false);
        } catch (RuntimeException failure) {
            if (key != null) {
                idempotency.release(organizationId, principal.userId(), key);
            }
            throw failure;
        }
    }

    public ActionDetailDto approve(UUID id, String comment) {
        AuthPrincipal principal = currentUserProvider.require();
        HrAction action = require(principal.organizationId(), id);
        requireTransition(action, ActionStatus.APPROVED);
        ApprovalPolicy.Route route = approvalService.routeFor(principal.organizationId(), action);
        boolean ownerOverride = false;
        if (!approvalService.canDecide(action, route, principal)) {
            // FR-ACT-6: сверх бюджета премию может провести владелец (budget.manage) с комментарием,
            // даже если по сумме её утверждает HR. Это не отменяет BR-ACT-1 — автор по-прежнему не утверждает.
            ownerOverride = action.getType() == ActionType.BONUS
                    && accessPolicy.has(Permission.BUDGET_MANAGE)
                    && !action.getProposedBy().equals(principal.userId())
                    && comment != null
                    && !comment.isBlank()
                    && budgetService.exceedsBudget(principal.organizationId(), action);
            if (!ownerOverride) {
                approvalService.assertCanDecide(action, route, principal);
            }
        }
        if (route.selfApproved() && (comment == null || comment.isBlank())) {
            throw ApiException.validation(
                    "comment", "Для самоутверждения обязателен комментарий: объясните, почему премию утверждаете вы (BR-ACT-6)");
        }
        boolean overBudget = false;
        if (action.getType() == ActionType.BONUS) {
            BudgetService.Reservation reservation =
                    budgetService.reserve(principal.organizationId(), action, principal, comment);
            action.setBudgetId(reservation.budgetId());
            action.setOverBudget(reservation.overBudget());
            overBudget = reservation.overBudget();
        }
        ActionStatus from = action.getStatus();
        action.setStatus(ActionStatus.APPROVED);
        action.setDecidedBy(principal.userId());
        action.setDecidedAt(Instant.now());
        action.setDecisionComment(comment);
        if (route.selfApproved()) {
            action.setSelfApproved(true);
        }
        actions.save(action);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rule", route.rule());
        payload.put("route", route.kind().name());
        payload.put("overBudget", overBudget);
        payload.put("ownerOverride", ownerOverride);
        payload.put("selfApproved", route.selfApproved());
        writeEvent(
                action,
                route.selfApproved() ? ActionEventType.SELF_APPROVED : ActionEventType.APPROVED,
                principal.userId(),
                from,
                ActionStatus.APPROVED,
                payload);
        auditStatus(action, principal.userId(), from, ActionStatus.APPROVED, route.rule());
        if (route.selfApproved()) {
            auditFacade.record(
                    principal.organizationId(),
                    principal.userId(),
                    AuditEventType.ACTION_SELF_APPROVED,
                    "action",
                    action.getId().toString(),
                    Map.of("rule", route.rule()));
        }
        publish(action);
        notifyDecided(action, "ACTION_APPROVED", "Действие утверждено", comment);
        if (overBudget) {
            notifyBudgetExceeded(action, principal);
        }
        return detail(action, accessPolicy.scopeOf(Permission.ACTION_READ));
    }

    public ActionDetailDto reject(UUID id, String comment) {
        if (comment == null || comment.isBlank()) {
            throw ApiException.validation("comment", "Комментарий обязателен: объясните причину отклонения (FR-ACT-3)");
        }
        AuthPrincipal principal = currentUserProvider.require();
        HrAction action = require(principal.organizationId(), id);
        requireTransition(action, ActionStatus.REJECTED);
        ApprovalPolicy.Route route = approvalService.routeFor(principal.organizationId(), action);
        approvalService.assertCanDecide(action, route, principal);
        ActionStatus from = action.getStatus();
        action.setStatus(ActionStatus.REJECTED);
        action.setDecidedBy(principal.userId());
        action.setDecidedAt(Instant.now());
        action.setDecisionComment(comment);
        actions.save(action);
        writeEvent(action, ActionEventType.REJECTED, principal.userId(), from, ActionStatus.REJECTED, Map.of("comment", comment, "rule", route.rule()));
        auditStatus(action, principal.userId(), from, ActionStatus.REJECTED, route.rule());
        publish(action);
        notifyDecided(action, "ACTION_REJECTED", "Действие отклонено", comment);
        return detail(action, accessPolicy.scopeOf(Permission.ACTION_READ));
    }

    public ActionDetailDto cancel(UUID id, CancelRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        HrAction action = require(principal.organizationId(), id);
        requireTransition(action, ActionStatus.CANCELLED);
        boolean author = action.getProposedBy().equals(principal.userId());
        if (!author && !accessPolicy.has(Permission.ACTION_APPROVE)) {
            throw ApiException.accessDenied("Отменить действие может автор предложения или HR");
        }
        ActionStatus from = action.getStatus();
        action.setStatus(ActionStatus.CANCELLED);
        actions.save(action);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("comment", request.comment());
        payload.put("byAuthor", author);
        writeEvent(action, ActionEventType.CANCELLED, principal.userId(), from, ActionStatus.CANCELLED, payload);
        auditStatus(action, principal.userId(), from, ActionStatus.CANCELLED, author ? "author" : "hr");
        publish(action);
        return detail(action, accessPolicy.scopeOf(Permission.ACTION_READ));
    }

    public ActionDetailDto done(UUID id, DoneRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        HrAction action = require(principal.organizationId(), id);
        requireTransition(action, ActionStatus.DONE);
        Role.Scope scope = accessPolicy.scopeOf(Permission.ACTION_EXECUTE);
        if (scope != Role.Scope.ALL) {
            if (!accessPolicy.canAccessEmployee(action.getEmployeeId(), Permission.ACTION_EXECUTE)) {
                throw ApiException.accessDenied("Нет доступа к действиям этого сотрудника");
            }
            boolean own = principal.employeeId().equals(action.getResponsibleId())
                    || principal.userId().equals(action.getProposedBy());
            if (!own) {
                throw ApiException.accessDenied("Отметить выполнение может ответственный, автор предложения или HR");
            }
        }
        ActionStatus from = action.getStatus();
        action.setStatus(ActionStatus.DONE);
        action.setOutcome(request.outcome());
        action.setOutcomeComment(request.comment());
        action.setDoneAt(Instant.now());
        actions.save(action);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("outcome", request.outcome().name());
        payload.put("comment", request.comment());
        writeEvent(action, ActionEventType.DONE, principal.userId(), from, ActionStatus.DONE, payload);
        auditStatus(action, principal.userId(), from, ActionStatus.DONE, request.outcome().name());
        publish(action);
        notifyDone(action);
        return detail(action, accessPolicy.scopeOf(Permission.ACTION_READ));
    }

    // ------------------------------------------------------------------ внутреннее

    private ActionDetailDto createInternal(UUID organizationId, AuthPrincipal principal, CreateActionRequest request) {
        UUID employeeId = request.employeeId();
        OrgFacade.EmployeeInfo employee = orgFacade
                .findEmployee(organizationId, employeeId)
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.ACTION_PROPOSE);
        if (employee.status() == EmployeeStatus.LEFT) {
            throw new ApiException(
                    ApiErrorCode.ACTION_NOT_AVAILABLE, "Действие по сотруднику со статусом «Ушёл» создать нельзя (BR-ACT-8)");
        }
        String description = request.description() == null ? "" : request.description().trim();
        if (description.length() < 10) {
            throw ApiException.validation("description", "Обоснование должно быть не короче 10 символов");
        }
        RetentionMeasureType measureType = null;
        if (request.type() == ActionType.RETENTION_MEASURE) {
            if (request.measureTypeCode() == null || request.measureTypeCode().isBlank()) {
                throw ApiException.validation("measureTypeCode", "Выберите вид меры удержания");
            }
            measureType = actionTypes.require(organizationId, request.measureTypeCode());
        } else if (request.rewardLevel() == null) {
            throw ApiException.validation("rewardLevel", "Выберите уровень поощрения S, M или L");
        }
        LocalDate today = today(organizationId);
        if (request.dueDate() != null && request.dueDate().isBefore(today)) {
            throw ApiException.validation("dueDate", "Срок не может быть в прошлом");
        }
        if (request.responsibleId() != null
                && orgFacade.findEmployee(organizationId, request.responsibleId()).isEmpty()) {
            throw ApiException.validation("responsibleId", "Ответственный не найден");
        }

        // FR-ACT-5: активное действие того же типа и вида блокирует создание нового
        String forceReason = firstNonBlank(request.reason(), request.forceReason());
        boolean duplicate = measureType != null
                ? actions.existsByOrganizationIdAndEmployeeIdAndTypeAndMeasureTypeIdAndStatusIn(
                        organizationId, employeeId, ActionType.RETENTION_MEASURE, measureType.getId(), ACTIVE_STATUSES)
                : actions.existsByOrganizationIdAndEmployeeIdAndTypeAndStatusIn(
                        organizationId, employeeId, ActionType.BONUS, ACTIVE_STATUSES);
        if (duplicate && (!Boolean.TRUE.equals(request.force()) || forceReason == null)) {
            throw new ApiException(
                    ApiErrorCode.DUPLICATE_ACTION,
                    "По сотруднику уже есть активное действие этого типа. Подтвердите создание ещё одного и укажите причину");
        }
        boolean forced = duplicate;

        ObjectNode basis = buildBasis(organizationId, employeeId);
        String riskLevel = basis.path("riskLevel").isTextual() ? basis.path("riskLevel").asText() : "NONE";
        Double kpi = basis.path("kpi").isNumber() ? basis.path("kpi").asDouble() : null;

        BigDecimal amount = null;
        String currency = null;
        if (request.type() == ActionType.BONUS) {
            RewardService.Calculation calculation =
                    rewardService.calculate(organizationId, employeeId, request.rewardLevel(), riskLevel, kpi);
            amount = calculation.amount();
            currency = calculation.currency();
            basis.put("rewardPercent", calculation.percent());
            basis.put("rewardCap", calculation.cap());
            basis.put("retentionMultiplier", calculation.retentionMultiplier());
            basis.put("segment", calculation.segment());
        }

        ApprovalPolicy.Route route =
                approvalService.route(organizationId, request.type(), amount, principal.role(), principal.userId());

        HrAction action = new HrAction();
        action.setOrganizationId(organizationId);
        action.setEmployeeId(employeeId);
        action.setType(request.type());
        action.setMeasureTypeId(measureType == null ? null : measureType.getId());
        action.setTitle(request.title().trim());
        action.setDescription(description);
        action.setProposedBy(principal.userId());
        action.setResponsibleId(request.responsibleId());
        action.setDueDate(request.dueDate());
        action.setRewardLevel(request.rewardLevel());
        action.setAmount(amount);
        action.setCurrency(currency);
        action.setBasis(basis);
        action.setStatus(route.autoApproved() ? ActionStatus.APPROVED : ActionStatus.PROPOSED);
        if (route.autoApproved()) {
            action.setDecidedAt(Instant.now());
        }
        HrAction saved = actions.save(action);

        Map<String, Object> created = new LinkedHashMap<>();
        created.put("type", saved.getType().name());
        created.put("route", route.kind().name());
        created.put("rule", route.rule());
        if (saved.getAmount() != null) {
            created.put("amount", saved.getAmount().setScale(2).toPlainString());
        }
        if (forced) {
            created.put("reason", forceReason);
        }
        writeEvent(saved, ActionEventType.CREATED, principal.userId(), null, saved.getStatus(), created);
        if (forced) {
            writeEvent(
                    saved,
                    ActionEventType.DUPLICATE_FORCED,
                    principal.userId(),
                    saved.getStatus(),
                    saved.getStatus(),
                    Map.of("reason", forceReason));
        }
        if (route.autoApproved()) {
            writeEvent(
                    saved,
                    ActionEventType.AUTO_APPROVED,
                    principal.userId(),
                    ActionStatus.PROPOSED,
                    ActionStatus.APPROVED,
                    Map.of("rule", route.rule()));
        }

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("type", saved.getType().name());
        auditDetails.put("status", saved.getStatus().name());
        auditDetails.put("route", route.kind().name());
        if (saved.getAmount() != null) {
            auditDetails.put("amount", saved.getAmount().setScale(2).toPlainString());
        }
        auditFacade.record(
                organizationId,
                principal.userId(),
                AuditEventType.ACTION_CREATED,
                "action",
                saved.getId().toString(),
                auditDetails);
        publish(saved);
        if (!route.autoApproved()) {
            notifyApprovalNeeded(organizationId, saved, route);
        }
        return detail(saved, accessPolicy.scopeOf(Permission.ACTION_READ));
    }

    private ActionDetailDto detail(HrAction action, Role.Scope scope) {
        List<HrActionEvent> history = events.findByActionIdOrderByAtAsc(action.getId());
        return mapper.toDetail(action, history, viewFor(scope), today(action.getOrganizationId()));
    }

    private void assertVisible(HrAction action, Role.Scope scope, AuthPrincipal principal) {
        if (scope == Role.Scope.SELF) {
            boolean visible = action.getEmployeeId().equals(principal.employeeId())
                    && action.getType() == ActionType.BONUS
                    && BONUS_VISIBLE_STATUSES.contains(action.getStatus());
            if (!visible) {
                throw ApiException.accessDenied("Нет доступа к этому действию");
            }
        } else if (scope == Role.Scope.TEAM) {
            accessPolicy.assertCanAccessEmployee(action.getEmployeeId(), Permission.ACTION_READ);
        }
    }

    private HrAction require(UUID organizationId, UUID id) {
        return actions
                .findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Действие не найдено"));
    }

    private void requireTransition(HrAction action, ActionStatus target) {
        if (ActionTransitions.canTransition(action.getStatus(), target)) {
            return;
        }
        throw new ApiException(
                ApiErrorCode.INVALID_TRANSITION,
                "Нельзя перевести действие из «" + action.getStatus().titleRu() + "» в «" + target.titleRu()
                        + "». Допустимо: " + allowedRu(action.getStatus()) + " (FR-ACT-3)");
    }

    private String allowedRu(ActionStatus status) {
        Set<ActionStatus> allowed = ActionTransitions.allowed(status);
        return allowed.isEmpty()
                ? "переходов нет"
                : allowed.stream().map(ActionStatus::titleRu).collect(Collectors.joining(", "));
    }

    private List<ActionStatus> statusesFor(String tab, ActionStatus status) {
        if (status != null) {
            return List.of(status);
        }
        if (tab == null || tab.isBlank() || "all".equalsIgnoreCase(tab) || "overdue".equalsIgnoreCase(tab)) {
            return null;
        }
        return switch (tab.toLowerCase(Locale.ROOT)) {
            case "proposed" -> List.of(ActionStatus.PROPOSED);
            case "active" -> List.of(ActionStatus.APPROVED);
            case "closed" -> List.of(ActionStatus.REJECTED, ActionStatus.CANCELLED, ActionStatus.DONE);
            default -> throw ApiException.validation("tab", "Неизвестная вкладка: используйте proposed, active, closed, overdue или all");
        };
    }

    private ActionMapper.View viewFor(Role.Scope scope) {
        return switch (scope) {
            case ALL -> ActionMapper.View.FULL;
            case TEAM -> ActionMapper.View.TEAM;
            case SELF -> ActionMapper.View.EMPLOYEE;
        };
    }

    private ObjectNode buildBasis(UUID organizationId, UUID employeeId) {
        ObjectNode basis = objectMapper.createObjectNode();
        basis.put("createdAt", Instant.now().toString());
        basis.put("riskLevel", "NONE");
        riskFacade.latest(organizationId, employeeId).ifPresent(view -> {
            if (view.snapshotId() != null) {
                basis.put("snapshotId", view.snapshotId().toString());
            }
            if (view.score() != null) {
                basis.put("riskScore", view.score());
            }
            if (view.level() != null) {
                basis.put("riskLevel", view.level().name());
            }
            basis.put("coverage", view.coverage());
            if (view.algorithm() != null) {
                basis.put("algorithm", view.algorithm().name());
            }
            if (view.computedAt() != null) {
                basis.put("computedAt", view.computedAt().toString());
            }
        });
        signalsFacade.kpi(organizationId, employeeId, null).ifPresent(kpi -> {
            if (kpi.kpi() != null) {
                basis.put("kpi", kpi.kpi());
            }
            if (kpi.period() != null) {
                basis.put("kpiPeriod", kpi.period().toString());
            }
        });
        OrgFacade.EmployeeInfo employee = orgFacade.requireEmployee(organizationId, employeeId);
        if (employee.departmentId() != null) {
            basis.put("departmentId", employee.departmentId().toString());
        }
        if (employee.managerId() != null) {
            basis.put("managerId", employee.managerId().toString());
        }
        return basis;
    }

    private void writeEvent(
            HrAction action,
            ActionEventType type,
            UUID actorId,
            ActionStatus from,
            ActionStatus to,
            Map<String, Object> payload) {
        eventWriter.write(action, type, actorId, from, to, payload);
    }

    private void auditStatus(HrAction action, UUID actorId, ActionStatus from, ActionStatus to, String rule) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("from", from.name());
        details.put("to", to.name());
        details.put("rule", rule);
        auditFacade.record(
                action.getOrganizationId(),
                actorId,
                AuditEventType.ACTION_STATUS_CHANGED,
                "action",
                action.getId().toString(),
                details);
    }

    private void publish(HrAction action) {
        publisher.publishEvent(
                new Events.ActionStatusChanged(action.getOrganizationId(), Set.of(action.getEmployeeId())));
    }

    private void notifyApprovalNeeded(UUID organizationId, HrAction action, ApprovalPolicy.Route route) {
        approvalService
                .approverUserId(organizationId, route, action.getProposedBy())
                .ifPresent(userId -> notifyUser(
                        organizationId,
                        userId,
                        "ACTION_TO_APPROVE",
                        "Действие ждёт согласования",
                        action.getTitle(),
                        "/actions/" + action.getId()));
    }

    private void notifyDecided(HrAction action, String type, String title, String comment) {
        String body = comment == null || comment.isBlank() ? action.getTitle() : action.getTitle() + ": " + comment;
        notifyUser(action.getOrganizationId(), action.getProposedBy(), type, title, body, "/actions/" + action.getId());
    }

    /** {@code ACTION_DONE} (D-102): о выполнении узнают автор предложения и HR. */
    private void notifyDone(HrAction action) {
        String body = action.getTitle();
        java.util.LinkedHashSet<UUID> recipients = new java.util.LinkedHashSet<>();
        recipients.add(action.getProposedBy());
        for (com.keepsense.identity.IdentityFacade.UserInfo hr :
                identityFacade.activeUsersByRole(action.getOrganizationId(), Role.HR)) {
            recipients.add(hr.userId());
        }
        for (UUID userId : recipients) {
            notifyUser(action.getOrganizationId(), userId, "ACTION_DONE", "Действие выполнено", body, "/actions/" + action.getId());
        }
    }

    /** {@code BUDGET_EXCEEDED} (FR-ACT-6, D-102): владелец должен знать о проведении сверх бюджета. */
    private void notifyBudgetExceeded(HrAction action, AuthPrincipal actor) {
        String body = action.getTitle() + ": утверждено сверх бюджета " + actor.fullName();
        for (com.keepsense.identity.IdentityFacade.UserInfo owner :
                identityFacade.activeUsersByRole(action.getOrganizationId(), Role.OWNER)) {
            notifyUser(
                    action.getOrganizationId(),
                    owner.userId(),
                    "BUDGET_EXCEEDED",
                    "Превышение бюджета",
                    body,
                    "/actions/" + action.getId());
        }
    }

    private void notifyUser(
            UUID organizationId, UUID userId, String type, String title, String body, String link) {
        NotificationPort port = notifications.getIfAvailable();
        if (port == null || userId == null) {
            return;
        }
        try {
            port.notify(organizationId, userId, type, title, body, link);
        } catch (RuntimeException failure) {
            log.warn("Уведомление {} не отправлено пользователю {}: {}", type, userId, failure.getMessage());
        }
    }

    private LocalDate today(UUID organizationId) {
        return LocalDate.now(ZoneId.of(orgFacade.organization(organizationId).timezone()));
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        if (second != null && !second.isBlank()) {
            return second.trim();
        }
        return null;
    }

    /** Итог действия для метрик — оставлено для модуля аналитики через {@link ActionsFacade}. */
    @Transactional(readOnly = true)
    public Optional<ActionOutcome> outcomeOf(UUID organizationId, UUID actionId) {
        return actions.findByIdAndOrganizationId(actionId, organizationId).map(HrAction::getOutcome);
    }
}