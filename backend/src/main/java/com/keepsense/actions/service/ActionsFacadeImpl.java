package com.keepsense.actions.service;

import com.keepsense.actions.ActionsFacade;
import com.keepsense.actions.api.BudgetDto;
import com.keepsense.actions.api.OutcomeSummaryDto;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.ApprovalPolicy;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.repo.ExitEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.actions.repo.RetentionMeasureTypeRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.ports.ActiveActionPort;
import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Порт «есть активное действие» для радара рисков (FR-RSK-4) и витрина действий для «Моей очереди» (M5).
 * Реализует одновременно {@link ActiveActionPort} и {@link ActionsFacade}.
 */
@Service
@Transactional(readOnly = true)
public class ActionsFacadeImpl implements ActionsFacade, ActiveActionPort {

    private static final List<ActionStatus> ACTIVE = List.of(ActionStatus.PROPOSED, ActionStatus.APPROVED);
    private static final List<ActionStatus> MY_PROPOSAL_STATUSES =
            List.of(ActionStatus.PROPOSED, ActionStatus.APPROVED);
    private static final List<ActionStatus> REWARD_STATUSES = List.of(ActionStatus.APPROVED, ActionStatus.DONE);

    private final HrActionRepository actions;
    private final ExitEventRepository exitEvents;
    private final RetentionMeasureTypeRepository measureTypes;
    private final OrgFacade orgFacade;
    private final ApprovalService approvalService;
    private final BudgetService budgetService;
    private final OutcomeSummaryService outcomeSummaryService;

    public ActionsFacadeImpl(
            HrActionRepository actions,
            ExitEventRepository exitEvents,
            RetentionMeasureTypeRepository measureTypes,
            OrgFacade orgFacade,
            ApprovalService approvalService,
            BudgetService budgetService,
            OutcomeSummaryService outcomeSummaryService) {
        this.actions = actions;
        this.exitEvents = exitEvents;
        this.measureTypes = measureTypes;
        this.orgFacade = orgFacade;
        this.approvalService = approvalService;
        this.budgetService = budgetService;
        this.outcomeSummaryService = outcomeSummaryService;
    }

    @Override
    public Set<UUID> withActiveAction(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(actions.findEmployeeIdsWithStatusIn(organizationId, ACTIVE, employeeIds));
    }

    @Override
    public long countProposed(UUID organizationId) {
        return actions.countByOrganizationIdAndStatus(organizationId, ActionStatus.PROPOSED);
    }

    @Override
    public long countOverdue(UUID organizationId) {
        return actions.countByOrganizationIdAndStatusAndDueDateBefore(organizationId, ActionStatus.APPROVED, today(organizationId));
    }

    @Override
    public long countActiveForEmployee(UUID organizationId, UUID employeeId) {
        return actions.findByOrganizationIdAndEmployeeIdAndStatusIn(organizationId, employeeId, ACTIVE).size();
    }

    @Override
    public boolean hasExit(UUID organizationId, UUID employeeId) {
        return exitEvents.existsByOrganizationIdAndEmployeeId(organizationId, employeeId);
    }

    // ------------------------------------------------------------------ очередь

    @Override
    public List<ActionBrief> pendingFor(UUID organizationId, UUID actorUserId, Role actorRole) {
        List<HrAction> candidates = actions.findByOrganizationIdAndStatus(organizationId, ActionStatus.PROPOSED);
        Map<UUID, String> names = employeeNames(organizationId, candidates);
        List<ActionBrief> result = new ArrayList<>();
        for (HrAction action : candidates) {
            ApprovalPolicy.Route route = approvalService.routeFor(organizationId, action);
            boolean author = action.getProposedBy().equals(actorUserId);
            if (ApprovalPolicy.INSTANCE.canDecide(route, actorRole, author)) {
                result.add(brief(organizationId, action, names));
            }
        }
        result.sort(Comparator.comparing(ActionBrief::createdAt));
        return result;
    }

    @Override
    public List<ActionBrief> overdue(UUID organizationId) {
        LocalDate today = today(organizationId);
        List<HrAction> found = actions.findByOrganizationIdAndStatus(organizationId, ActionStatus.APPROVED).stream()
                .filter(action -> action.getDueDate() != null && action.getDueDate().isBefore(today))
                .sorted(Comparator.comparing(HrAction::getDueDate))
                .toList();
        Map<UUID, String> names = employeeNames(organizationId, found);
        return found.stream().map(action -> brief(organizationId, action, names)).toList();
    }

    @Override
    public List<ActionBrief> proposedBy(UUID organizationId, UUID userId) {
        List<HrAction> found =
                actions.findByOrganizationIdAndProposedByAndStatusIn(organizationId, userId, MY_PROPOSAL_STATUSES);
        Map<UUID, String> names = employeeNames(organizationId, found);
        return found.stream().map(action -> brief(organizationId, action, names)).toList();
    }

    @Override
    public List<ActionBrief> rewardsFor(UUID organizationId, UUID employeeId) {
        if (employeeId == null) {
            return List.of();
        }
        List<HrAction> found = actions.findByOrganizationIdAndEmployeeIdAndTypeAndStatusIn(
                organizationId, employeeId, ActionType.BONUS, REWARD_STATUSES);
        Map<UUID, String> names = employeeNames(organizationId, found);
        return found.stream()
                .sorted(Comparator.comparing(HrAction::getCreatedAt).reversed())
                .map(action -> brief(organizationId, action, names))
                .toList();
    }

    @Override
    public BudgetSummary budgetSummary(UUID organizationId) {
        List<BudgetDto> budgets = budgetService.list(organizationId);
        BigDecimal limit = BigDecimal.ZERO;
        BigDecimal reserved = BigDecimal.ZERO;
        BigDecimal spent = BigDecimal.ZERO;
        BigDecimal remaining = BigDecimal.ZERO;
        boolean overBudget = false;
        for (BudgetDto budget : budgets) {
            limit = limit.add(nullSafe(budget.limit()));
            reserved = reserved.add(nullSafe(budget.reserved()));
            spent = spent.add(nullSafe(budget.spent()));
            remaining = remaining.add(nullSafe(budget.remaining()));
            overBudget = overBudget || budget.overBudget();
        }
        String currency = budgets.isEmpty()
                ? orgFacade.organization(organizationId).currency()
                : budgets.get(0).currency();
        return new BudgetSummary(limit, reserved, spent, remaining, currency, overBudget);
    }

    @Override
    public OutcomeBrief outcomeBrief(UUID organizationId) {
        OutcomeSummaryDto summary = outcomeSummaryService.summary(6);
        long total = 0;
        long done = 0;
        long effective = 0;
        for (OutcomeSummaryDto.TypeStat stat : summary.byType()) {
            total += stat.total();
            done += stat.done();
            effective += stat.effective();
        }
        double rate = done == 0 ? 0.0 : BigDecimal.valueOf((double) effective / done)
                .setScale(3, java.math.RoundingMode.HALF_UP)
                .doubleValue();
        return new OutcomeBrief(total, done, effective, rate, summary.disclaimer());
    }

    @Override
    public OutcomeStats outcomeStats(UUID organizationId) {
        return outcomeStats(organizationId, 6);
    }

    @Override
    public OutcomeStats outcomeStats(UUID organizationId, int periodMonths) {
        OutcomeSummaryDto summary = outcomeSummaryService.summary(periodMonths);
        List<TypeOutcome> byType = summary.byType().stream()
                .map(stat -> new TypeOutcome(
                        stat.type(),
                        stat.typeTitle(),
                        stat.total(),
                        stat.done(),
                        stat.effective(),
                        stat.effectiveRate(),
                        stat.avgRiskDelta30(),
                        stat.avgRiskDelta60(),
                        stat.avgRiskDelta90()))
                .toList();
        List<GroupOutcome> comparison = summary.comparison().stream()
                .map(group -> new GroupOutcome(
                        group.group(), group.title(), group.size(), group.retention6m(), group.retention12m()))
                .toList();
        OutcomeSummaryDto.ModelQuality quality = summary.modelQuality();
        ModelQualityOutcome modelQuality = new ModelQualityOutcome(
                quality.exits(),
                quality.exitsWithHigh90d(),
                quality.highBeforeExitRate(),
                quality.actionsWithFollowup(),
                quality.avgRiskDelta90());
        return new OutcomeStats(byType, comparison, modelQuality, summary.disclaimer());
    }

    @Override
    public DecisionStats decisionStats(UUID organizationId, java.time.Instant from) {
        return new DecisionStats(
                actions.countByOrganizationIdAndCreatedAtGreaterThanEqual(organizationId, from),
                actions.countByOrganizationIdAndDecidedAtGreaterThanEqual(organizationId, from));
    }

    @Override
    public java.util.Optional<java.time.Instant> firstActionAt(UUID organizationId) {
        return actions.findFirstByOrganizationIdOrderByCreatedAtAsc(organizationId).map(HrAction::getCreatedAt);
    }

    @Override
    public long totalActions(UUID organizationId) {
        return actions.countByOrganizationId(organizationId);
    }

    // ------------------------------------------------------------------ внутреннее

    private ActionBrief brief(UUID organizationId, HrAction action, Map<UUID, String> names) {
        return new ActionBrief(
                action.getId(),
                action.getEmployeeId(),
                names.getOrDefault(action.getEmployeeId(), ""),
                action.getTitle(),
                action.getType().name(),
                typeTitle(organizationId, action),
                action.getStatus().name(),
                action.getDueDate(),
                action.getAmount(),
                action.getProposedBy(),
                action.getResponsibleId(),
                action.getCreatedAt(),
                action.getDoneAt(),
                action.getOutcome() == null ? null : action.getOutcome().name(),
                action.isOverBudget());
    }

    private String typeTitle(UUID organizationId, HrAction action) {
        if (action.getMeasureTypeId() == null) {
            return action.getType().titleRu();
        }
        return measureTypes
                .findById(action.getMeasureTypeId())
                .map(RetentionMeasureType::getTitle)
                .orElse(action.getType().titleRu());
    }

    private Map<UUID, String> employeeNames(UUID organizationId, List<HrAction> found) {
        Map<UUID, String> names = new LinkedHashMap<>();
        if (found.isEmpty()) {
            return names;
        }
        List<UUID> ids = found.stream().map(HrAction::getEmployeeId).distinct().toList();
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, ids)) {
            names.put(employee.id(), employee.fullName());
        }
        return names;
    }

    private static BigDecimal nullSafe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private LocalDate today(UUID organizationId) {
        return LocalDate.now(ZoneId.of(orgFacade.organization(organizationId).timezone()));
    }
}
