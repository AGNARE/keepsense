package com.keepsense.actions.service;

import com.keepsense.actions.api.BudgetDto;
import com.keepsense.actions.api.BudgetRequest;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.Budget;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.repo.BudgetRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Permission;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Бюджет мотивации (ТЗ 4.9). Резерв и расход не хранятся отдельными колонками: они считаются по действиям
 * ({@code reserved} — утверждённые премии, {@code spent} — выполненные), поэтому остаток всегда согласован.
 *
 * <p>Утверждение премии без бюджета — 409 {@code BUDGET_NOT_SET}; нехватка — 409 {@code BUDGET_EXCEEDED},
 * обойти её может только владелец ({@code budget.manage}) с комментарием, действие получает метку
 * {@code over_budget} (FR-ACT-6).
 */
@Service
@Transactional
public class BudgetService {

    private static final List<ActionStatus> BUDGET_STATUSES = List.of(ActionStatus.APPROVED, ActionStatus.DONE);

    /** Результат резервирования при утверждении. */
    public record Reservation(UUID budgetId, boolean overBudget) {}

    private final BudgetRepository budgetRepository;
    private final HrActionRepository actionRepository;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final AuditFacade auditFacade;

    public BudgetService(
            BudgetRepository budgetRepository,
            HrActionRepository actionRepository,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            AuditFacade auditFacade) {
        this.budgetRepository = budgetRepository;
        this.actionRepository = actionRepository;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.auditFacade = auditFacade;
    }

    @Transactional(readOnly = true)
    public List<BudgetDto> list(UUID organizationId) {
        Map<UUID, BigDecimal> approved = new HashMap<>();
        Map<UUID, BigDecimal> done = new HashMap<>();
        for (HrActionRepository.BudgetUsage usage :
                actionRepository.budgetUsage(organizationId, BUDGET_STATUSES)) {
            if (usage.getStatus() == ActionStatus.APPROVED) {
                approved.put(usage.getBudgetId(), nz(usage.getTotal()));
            } else {
                done.put(usage.getBudgetId(), nz(usage.getTotal()));
            }
        }
        Map<UUID, String> departments = departmentNames(organizationId);
        return budgetRepository.findByOrganizationIdOrderByPeriodStartDesc(organizationId).stream()
                .map(budget -> toDto(
                        budget,
                        approved.getOrDefault(budget.getId(), BigDecimal.ZERO.setScale(2)),
                        done.getOrDefault(budget.getId(), BigDecimal.ZERO.setScale(2)),
                        departments))
                .toList();
    }

    public BudgetDto create(UUID organizationId, BudgetRequest request, UUID actorUserId) {
        Budget budget = new Budget();
        budget.setOrganizationId(organizationId);
        apply(budget, organizationId, request);
        Budget saved = budgetRepository.save(budget);
        auditFacade.record(
                organizationId,
                actorUserId,
                AuditEventType.BUDGET_CHANGED,
                "budget",
                saved.getId().toString(),
                details(saved, "created"));
        return toDto(saved, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2), departmentNames(organizationId));
    }

    public BudgetDto update(UUID organizationId, UUID budgetId, BudgetRequest request, UUID actorUserId) {
        Budget budget = budgetRepository
                .findByIdAndOrganizationId(budgetId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Бюджет не найден"));
        Map<String, Object> before = details(budget, "updated");
        apply(budget, organizationId, request);
        Budget saved = budgetRepository.save(budget);
        Map<String, Object> details = new LinkedHashMap<>(details(saved, "updated"));
        details.put("before", before);
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.BUDGET_CHANGED, "budget", saved.getId().toString(), details);
        return toDto(
                saved,
                sum(saved.getId(), ActionStatus.APPROVED),
                sum(saved.getId(), ActionStatus.DONE),
                departmentNames(organizationId));
    }

    /**
     * Зарезервировать сумму премии при утверждении (FR-ACT-6).
     *
     * @throws ApiException {@code BUDGET_NOT_SET}, если на период нет бюджета, {@code BUDGET_EXCEEDED}, если
     *     не хватает остатка и утверждающий не владелец либо не дал комментарий
     */
    public Reservation reserve(UUID organizationId, HrAction action, AuthPrincipal actor, String comment) {
        UUID departmentId = orgFacade
                .findEmployee(organizationId, action.getEmployeeId())
                .map(OrgFacade.EmployeeInfo::departmentId)
                .orElse(null);
        LocalDate today = LocalDate.now(zone(organizationId));
        Budget budget = applicable(organizationId, departmentId, today)
                .orElseThrow(() -> new ApiException(
                        ApiErrorCode.BUDGET_NOT_SET,
                        "На период не задан бюджет. Владелец может задать его на экране «Действия → Бюджет» (/app/actions/budgets)"));
        BigDecimal reserved = sum(budget.getId(), ActionStatus.APPROVED);
        BigDecimal spent = sum(budget.getId(), ActionStatus.DONE);
        BigDecimal available = budget.getAmount().subtract(reserved).subtract(spent);
        BigDecimal amount = action.getAmount() == null ? BigDecimal.ZERO : action.getAmount();
        if (amount.compareTo(available) > 0) {
            boolean canOverride = accessPolicy.has(Permission.BUDGET_MANAGE);
            if (!canOverride || comment == null || comment.isBlank()) {
                throw new ApiException(
                        ApiErrorCode.BUDGET_EXCEEDED,
                        "Недостаточно бюджета: остаток " + available.setScale(2) + ", требуется "
                                + amount.setScale(2)
                                + ". Владелец может утвердить сверх бюджета с комментарием (FR-ACT-6)");
            }
            return new Reservation(budget.getId(), true);
        }
        return new Reservation(budget.getId(), false);
    }

    /**
     * Превысит ли утверждение остаток бюджета (FR-ACT-6). Нужно, чтобы владелец мог провести премию сверх
     * бюджета даже когда по лимиту её утверждает HR. Нет бюджета — {@code false}: тогда будет BUDGET_NOT_SET.
     */
    @Transactional(readOnly = true)
    public boolean exceedsBudget(UUID organizationId, HrAction action) {
        if (action.getAmount() == null) {
            return false;
        }
        UUID departmentId = orgFacade
                .findEmployee(organizationId, action.getEmployeeId())
                .map(OrgFacade.EmployeeInfo::departmentId)
                .orElse(null);
        var budget = applicable(organizationId, departmentId, LocalDate.now(zone(organizationId)));
        if (budget.isEmpty()) {
            return false;
        }
        BigDecimal available = budget.get()
                .getAmount()
                .subtract(sum(budget.get().getId(), ActionStatus.APPROVED))
                .subtract(sum(budget.get().getId(), ActionStatus.DONE));
        return action.getAmount().compareTo(available) > 0;
    }

    /** Остаток на сегодня по бюджету, подходящему сотруднику (для виджета и подсказок). */
    @Transactional(readOnly = true)
    public Optional<BudgetDto> currentFor(UUID organizationId, UUID employeeId) {
        UUID departmentId = orgFacade
                .findEmployee(organizationId, employeeId)
                .map(OrgFacade.EmployeeInfo::departmentId)
                .orElse(null);
        return applicable(organizationId, departmentId, LocalDate.now(zone(organizationId)))
                .map(budget -> {
                    Map<UUID, BigDecimal> approved = new HashMap<>();
                    Map<UUID, BigDecimal> done = new HashMap<>();
                    for (HrActionRepository.BudgetUsage usage :
                            actionRepository.budgetUsage(organizationId, BUDGET_STATUSES)) {
                        if (usage.getStatus() == ActionStatus.APPROVED) {
                            approved.put(usage.getBudgetId(), nz(usage.getTotal()));
                        } else {
                            done.put(usage.getBudgetId(), nz(usage.getTotal()));
                        }
                    }
                    return toDto(
                            budget,
                            approved.getOrDefault(budget.getId(), BigDecimal.ZERO.setScale(2)),
                            done.getOrDefault(budget.getId(), BigDecimal.ZERO.setScale(2)),
                            departmentNames(organizationId));
                });
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private Optional<Budget> applicable(UUID organizationId, UUID departmentId, LocalDate date) {
        List<Budget> candidates = budgetRepository
                .findByOrganizationIdAndPeriodStartLessThanEqualAndPeriodEndGreaterThanEqual(
                        organizationId, date, date);
        return candidates.stream()
                .filter(budget -> budget.getDepartmentId() != null && budget.getDepartmentId().equals(departmentId))
                .findFirst()
                .or(() -> candidates.stream().filter(budget -> budget.getDepartmentId() == null).findFirst());
    }

    private BigDecimal sum(UUID budgetId, ActionStatus status) {
        BigDecimal value = actionRepository.sumByBudgetAndStatus(budgetId, status);
        return (value == null ? BigDecimal.ZERO : value).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private void apply(Budget budget, UUID organizationId, BudgetRequest request) {
        if (request.periodEnd().isBefore(request.periodStart())) {
            throw ApiException.validation("periodEnd", "Конец периода не может быть раньше начала");
        }
        if (request.amount().signum() < 0) {
            throw ApiException.validation("amount", "Сумма бюджета не может быть отрицательной");
        }
        if (request.departmentId() != null && departmentNames(organizationId).get(request.departmentId()) == null) {
            throw ApiException.validation("departmentId", "Подразделение не найдено");
        }
        budget.setDepartmentId(request.departmentId());
        budget.setPeriodStart(request.periodStart());
        budget.setPeriodEnd(request.periodEnd());
        budget.setAmount(request.amount().setScale(2, java.math.RoundingMode.HALF_UP));
        String currency = request.currency();
        budget.setCurrency(
                currency == null || currency.isBlank()
                        ? orgFacade.organization(organizationId).currency()
                        : currency.trim().toUpperCase());
    }

    private Map<String, Object> details(Budget budget, String action) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("operation", action);
        details.put("departmentId", budget.getDepartmentId() == null ? "" : budget.getDepartmentId().toString());
        details.put("periodStart", budget.getPeriodStart().toString());
        details.put("periodEnd", budget.getPeriodEnd().toString());
        details.put("amount", budget.getAmount().setScale(2).toPlainString());
        details.put("currency", budget.getCurrency());
        return details;
    }

    private Map<UUID, String> departmentNames(UUID organizationId) {
        Map<UUID, String> names = new HashMap<>();
        for (OrgFacade.DepartmentInfo department : orgFacade.departments(organizationId)) {
            names.put(department.id(), department.name());
        }
        return names;
    }

    private BudgetDto toDto(
            Budget budget,
            BigDecimal reserved,
            BigDecimal spent,
            Map<UUID, String> departmentNames) {
        BigDecimal remaining = budget.getAmount().subtract(reserved).subtract(spent).setScale(2);
        return new BudgetDto(
                budget.getId(),
                budget.getDepartmentId(),
                budget.getDepartmentId() == null ? null : departmentNames.get(budget.getDepartmentId()),
                budget.getPeriodStart(),
                budget.getPeriodEnd(),
                budget.getAmount().setScale(2),
                reserved.setScale(2),
                spent.setScale(2),
                remaining,
                budget.getCurrency(),
                remaining.signum() < 0);
    }

    private ZoneId zone(UUID organizationId) {
        return ZoneId.of(orgFacade.organization(organizationId).timezone());
    }
}