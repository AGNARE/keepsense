package com.keepsense.actions.service;

import com.keepsense.actions.api.OutcomeSummaryDto;
import com.keepsense.actions.domain.ActionOutcome;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.ActionFollowup;
import com.keepsense.actions.domain.ExitEvent;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.repo.ActionFollowupRepository;
import com.keepsense.actions.repo.BudgetRepository;
import com.keepsense.actions.repo.ExitEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.actions.repo.RetentionMeasureTypeRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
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
 * «Результаты мер» (FR-OUT-3, 5.10): эффективность по типам, динамика риска 30/60/90, группы сравнения
 * «мера была / был HIGH без действия», затраты и качество модели.
 *
 * <p>Всегда возвращаются размеры групп и оговорка «корреляция, не причинность»: экран не должен читаться как
 * доказательство эффекта меры.
 */
@Service
@Transactional(readOnly = true)
public class OutcomeSummaryService {

    public static final String DISCLAIMER =
            "Корреляция, не причинность: группы различаются исходным уровнем риска, KPI и условиями работы, "
                    + "поэтому разница в удержании не доказывает эффект меры. Смотрите на размеры групп.";

    private static final short[] FOLLOWUP_DAYS = {30, 60, 90};

    private final HrActionRepository actions;
    private final ActionFollowupRepository followups;
    private final ExitEventRepository exitEvents;
    private final BudgetRepository budgets;
    private final RetentionMeasureTypeRepository measureTypes;
    private final RiskFacade riskFacade;
    private final OrgFacade orgFacade;
    private final CurrentUserProvider currentUserProvider;

    public OutcomeSummaryService(
            HrActionRepository actions,
            ActionFollowupRepository followups,
            ExitEventRepository exitEvents,
            BudgetRepository budgets,
            RetentionMeasureTypeRepository measureTypes,
            RiskFacade riskFacade,
            OrgFacade orgFacade,
            CurrentUserProvider currentUserProvider) {
        this.actions = actions;
        this.followups = followups;
        this.exitEvents = exitEvents;
        this.budgets = budgets;
        this.measureTypes = measureTypes;
        this.riskFacade = riskFacade;
        this.orgFacade = orgFacade;
        this.currentUserProvider = currentUserProvider;
    }

    public OutcomeSummaryDto summary(Integer periodMonths) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        int months = periodMonths == null || periodMonths <= 0 ? 6 : Math.min(periodMonths, 12);
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        Instant now = Instant.now();
        Instant from = now.minus(Duration.ofDays(30L * months));
        LocalDate fromDate = LocalDate.ofInstant(from, zone);

        List<HrAction> periodActions =
                actions.findByOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(organizationId, from);
        Map<UUID, Map<Short, Short>> deltas = followupDeltas(organizationId, periodActions);
        List<OutcomeSummaryDto.TypeStat> byType = byType(organizationId, periodActions, deltas);
        OutcomeSummaryDto.CostStat costs = costs(organizationId, periodActions, fromDate);
        List<OutcomeSummaryDto.GroupCompare> comparison =
                comparison(organizationId, periodActions, from, fromDate, zone);
        OutcomeSummaryDto.ModelQuality modelQuality = modelQuality(organizationId, fromDate, deltas);
        return new OutcomeSummaryDto(months, now, byType, costs, comparison, modelQuality, DISCLAIMER);
    }

    private Map<UUID, Map<Short, Short>> followupDeltas(UUID organizationId, List<HrAction> actions) {
        Map<UUID, Map<Short, Short>> result = new HashMap<>();
        if (actions.isEmpty()) {
            return result;
        }
        List<UUID> ids = actions.stream().map(HrAction::getId).toList();
        for (ActionFollowup followup : followups.findByOrganizationIdAndActionIdIn(organizationId, ids)) {
            result.computeIfAbsent(followup.getActionId(), key -> new HashMap<>())
                    .put(followup.getDays(), followup.getScoreDelta());
        }
        return result;
    }

    private List<OutcomeSummaryDto.TypeStat> byType(
            UUID organizationId, List<HrAction> periodActions, Map<UUID, Map<Short, Short>> deltas) {
        Map<UUID, RetentionMeasureType> measures = new HashMap<>();
        for (RetentionMeasureType type : measureTypes.findByOrganizationIdOrderBySortAsc(organizationId)) {
            measures.put(type.getId(), type);
        }
        Map<String, List<HrAction>> grouped = new LinkedHashMap<>();
        for (HrAction action : periodActions) {
            String key = action.getType().name() + ":"
                    + (action.getMeasureTypeId() == null ? "-" : action.getMeasureTypeId().toString());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(action);
        }
        List<OutcomeSummaryDto.TypeStat> stats = new ArrayList<>();
        grouped.forEach((key, group) -> {
            HrAction sample = group.getFirst();
            RetentionMeasureType measure =
                    sample.getMeasureTypeId() == null ? null : measures.get(sample.getMeasureTypeId());
            long done = count(group, action -> action.getStatus() == ActionStatus.DONE);
            long effective = countOutcome(group, ActionOutcome.EFFECTIVE);
            long partial = countOutcome(group, ActionOutcome.PARTIAL);
            long notEffective = countOutcome(group, ActionOutcome.NOT_EFFECTIVE);
            long unknown = countOutcome(group, ActionOutcome.UNKNOWN);
            double effectiveRate =
                    done == 0 ? 0 : round3((double) effective / (double) done);
            BigDecimal cost = group.stream()
                    .filter(action -> action.getStatus() == ActionStatus.DONE && action.getAmount() != null)
                    .map(HrAction::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
            long overBudget = count(group, HrAction::isOverBudget);
            stats.add(new OutcomeSummaryDto.TypeStat(
                    sample.getType().name(),
                    sample.getType().titleRu(),
                    measure == null ? null : measure.getCode(),
                    measure == null ? null : measure.getTitle(),
                    group.size(),
                    done,
                    effective,
                    partial,
                    notEffective,
                    unknown,
                    effectiveRate,
                    avgDelta(group, deltas, (short) 30),
                    avgDelta(group, deltas, (short) 60),
                    avgDelta(group, deltas, (short) 90),
                    overBudget,
                    cost));
        });
        stats.sort(Comparator.comparingLong(OutcomeSummaryDto.TypeStat::total).reversed());
        return stats;
    }

    private OutcomeSummaryDto.CostStat costs(UUID organizationId, List<HrAction> periodActions, LocalDate fromDate) {
        BigDecimal limit = budgets.findByOrganizationIdOrderByPeriodStartDesc(organizationId).stream()
                .filter(budget -> !budget.getPeriodEnd().isBefore(fromDate))
                .map(budget -> budget.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal reserved = periodActions.stream()
                .filter(action -> action.getStatus() == ActionStatus.APPROVED && action.getAmount() != null)
                .map(HrAction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal spent = periodActions.stream()
                .filter(action -> action.getStatus() == ActionStatus.DONE && action.getAmount() != null)
                .map(HrAction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = limit.subtract(reserved).subtract(spent);
        return new OutcomeSummaryDto.CostStat(
                limit.setScale(2, RoundingMode.HALF_UP),
                reserved.setScale(2, RoundingMode.HALF_UP),
                spent.setScale(2, RoundingMode.HALF_UP),
                remaining.setScale(2, RoundingMode.HALF_UP),
                orgFacade.organization(organizationId).currency());
    }

    private List<OutcomeSummaryDto.GroupCompare> comparison(
            UUID organizationId, List<HrAction> periodActions, Instant from, LocalDate fromDate, ZoneId zone) {
        List<OrgFacade.EmployeeInfo> employees = orgFacade.allEmployees(organizationId);
        Map<UUID, OrgFacade.EmployeeInfo> byId = new HashMap<>();
        for (OrgFacade.EmployeeInfo employee : employees) {
            byId.put(employee.id(), employee);
        }

        Map<UUID, LocalDate> withAction = new LinkedHashMap<>();
        for (HrAction action : periodActions) {
            if (action.getStatus() == ActionStatus.REJECTED) {
                continue;
            }
            LocalDate created = LocalDate.ofInstant(action.getCreatedAt(), zone);
            withAction.merge(action.getEmployeeId(), created, (left, right) -> left.isBefore(right) ? left : right);
        }

        Set<UUID> candidates = new HashSet<>(byId.keySet());
        candidates.removeAll(withAction.keySet());
        Map<UUID, LocalDate> highNoAction = new LinkedHashMap<>();
        if (!candidates.isEmpty()) {
            for (RiskFacade.HighRiskEvent event : riskFacade.highRiskSince(organizationId, from, candidates)) {
                highNoAction.putIfAbsent(event.employeeId(), LocalDate.ofInstant(event.computedAt(), zone));
            }
        }

        Map<UUID, LocalDate> leftDates = leftDates(organizationId);
        List<OutcomeSummaryDto.GroupCompare> result = new ArrayList<>();
        result.add(group("WITH_ACTION", "Получили меру или поощрение", withAction, byId, leftDates));
        result.add(group("HIGH_NO_ACTION", "Был высокий уровень внимания без действия", highNoAction, byId, leftDates));
        return result;
    }

    private OutcomeSummaryDto.GroupCompare group(
            String code,
            String title,
            Map<UUID, LocalDate> referenceDates,
            Map<UUID, OrgFacade.EmployeeInfo> employees,
            Map<UUID, LocalDate> leftDates) {
        long size = referenceDates.size();
        if (size == 0) {
            return new OutcomeSummaryDto.GroupCompare(code, title, 0, null, null);
        }
        long retained6 = 0;
        long retained12 = 0;
        for (Map.Entry<UUID, LocalDate> entry : referenceDates.entrySet()) {
            OrgFacade.EmployeeInfo employee = employees.get(entry.getKey());
            if (employee == null) {
                continue;
            }
            if (isRetained(entry.getKey(), entry.getValue(), 6, leftDates)) {
                retained6++;
            }
            if (isRetained(entry.getKey(), entry.getValue(), 12, leftDates)) {
                retained12++;
            }
        }
        return new OutcomeSummaryDto.GroupCompare(
                code,
                title,
                size,
                round3((double) retained6 / (double) size),
                round3((double) retained12 / (double) size));
    }

    /** Остался ли сотрудник в компании через {@code months} месяцев после опорной даты (5.10). */
    private boolean isRetained(UUID employeeId, LocalDate reference, int months, Map<UUID, LocalDate> leftDates) {
        LocalDate leftAt = leftDates.get(employeeId);
        return leftAt == null || leftAt.isAfter(reference.plusMonths(months));
    }

    /** Даты ухода по exit_event: в EmployeeInfo отдельного поля нет, а retention считается по факту ухода. */
    private Map<UUID, LocalDate> leftDates(UUID organizationId) {
        Map<UUID, LocalDate> result = new HashMap<>();
        for (ExitEvent event : exitEvents.findByOrganizationIdOrderByLeftAtDesc(organizationId)) {
            result.put(event.getEmployeeId(), event.getLeftAt());
        }
        return result;
    }

    private OutcomeSummaryDto.ModelQuality modelQuality(
            UUID organizationId, LocalDate fromDate, Map<UUID, Map<Short, Short>> deltas) {
        List<ExitEvent> exits = exitEvents.findByOrganizationIdAndLeftAtGreaterThanEqual(organizationId, fromDate);
        long high = exits.stream().filter(event -> "HIGH".equals(event.getRiskLevel90dBefore())).count();
        long withFollowup = deltas.values().stream().filter(map -> map.containsKey((short) 90)).count();
        List<Integer> delta90 = new ArrayList<>();
        deltas.values().forEach(map -> {
            Short value = map.get((short) 90);
            if (value != null) {
                delta90.add(value.intValue());
            }
        });
        Double avg90 = delta90.isEmpty()
                ? null
                : round3(delta90.stream().mapToInt(Integer::intValue).average().orElse(0));
        return new OutcomeSummaryDto.ModelQuality(
                exits.size(),
                high,
                exits.isEmpty() ? null : round3((double) high / (double) exits.size()),
                withFollowup,
                avg90);
    }

    private long countOutcome(List<HrAction> group, ActionOutcome outcome) {
        return group.stream()
                .filter(action -> action.getStatus() == ActionStatus.DONE && action.getOutcome() == outcome)
                .count();
    }

    private long count(List<HrAction> group, java.util.function.Predicate<HrAction> predicate) {
        return group.stream().filter(predicate).count();
    }

    private Double avgDelta(List<HrAction> group, Map<UUID, Map<Short, Short>> deltas, short days) {
        List<Integer> values = new ArrayList<>();
        for (HrAction action : group) {
            Short value = deltas.getOrDefault(action.getId(), Map.of()).get(days);
            if (value != null) {
                values.add(value.intValue());
            }
        }
        if (values.isEmpty()) {
            return null;
        }
        return round3(values.stream().mapToInt(Integer::intValue).average().orElse(0));
    }

    private double round3(double value) {
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }
}