package com.keepsense.analytics.service;

import com.keepsense.actions.ActionsFacade;
import com.keepsense.analytics.api.MetricsResponse;
import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Бизнес-метрики (D-101, MET-BIZ-1…6). Окно {@code ?from&to}; по умолчанию 30 дней. */
@Service
@Transactional(readOnly = true)
public class BusinessMetricsService {

    private final ActionsFacade actionsFacade;
    private final RiskFacade riskFacade;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;

    public BusinessMetricsService(
            ActionsFacade actionsFacade,
            RiskFacade riskFacade,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider) {
        this.actionsFacade = actionsFacade;
        this.riskFacade = riskFacade;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
    }

    public MetricsResponse business(LocalDate from, LocalDate to) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        OrgFacade.OrgInfo organization = orgFacade.organization(organizationId);
        ZoneId zone = ZoneId.of(organization.timezone());
        LocalDate end = to == null ? LocalDate.now(zone) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end)) {
            throw ApiException.validation("from", "Начало окна позже конца");
        }
        int months = (int) Math.max(1, Math.min(12, Math.ceil((end.toEpochDay() - start.toEpochDay() + 1) / 30.0)));
        ActionsFacade.OutcomeStats outcome = actionsFacade.outcomeStats(organizationId, months);
        List<MetricsResponse.MetricDto> metrics = new ArrayList<>();
        metrics.add(effectiveness(outcome));
        metrics.add(riskDynamics(outcome));
        metrics.add(retention(outcome));
        metrics.add(costs(organizationId));
        metrics.add(modelQuality(outcome));
        metrics.add(costUnderRisk(organizationId));
        return new MetricsResponse(start.toString(), end.toString(), metrics);
    }

    private MetricsResponse.MetricDto effectiveness(ActionsFacade.OutcomeStats outcome) {
        long total = outcome.byType().stream().mapToLong(ActionsFacade.TypeOutcome::total).sum();
        long done = outcome.byType().stream().mapToLong(ActionsFacade.TypeOutcome::done).sum();
        long effective = outcome.byType().stream().mapToLong(ActionsFacade.TypeOutcome::effective).sum();
        double rate = done == 0 ? 0.0 : BigDecimal.valueOf((double) effective / done)
                .setScale(3, RoundingMode.HALF_UP)
                .doubleValue();
        List<Map<String, Object>> byType = outcome.byType().stream()
                .map(type -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("type", type.type());
                    row.put("title", type.typeTitle());
                    row.put("total", type.total());
                    row.put("done", type.done());
                    row.put("effective", type.effective());
                    row.put("effectiveRate", type.effectiveRate());
                    return row;
                })
                .toList();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("byType", byType);
        details.put("total", total);
        details.put("done", done);
        return new MetricsResponse.MetricDto(
                "MET-BIZ-1",
                "Эффективность мер",
                rate,
                "доля EFFECTIVE",
                details,
                done == 0 ? "Нет завершённых действий с итогом — метрика появится после первых DONE" : null);
    }

    private MetricsResponse.MetricDto riskDynamics(ActionsFacade.OutcomeStats outcome) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("avgRiskDelta30", weighted(outcome, 30));
        details.put("avgRiskDelta60", weighted(outcome, 60));
        details.put("avgRiskDelta90", weighted(outcome, 90));
        Double value = weighted(outcome, 90);
        return new MetricsResponse.MetricDto(
                "MET-BIZ-2",
                "Динамика риска до/после",
                value,
                "пунктов (90 дней)",
                details,
                value == null ? "Снимков через 30/60/90 дней после DONE ещё нет" : null);
    }

    private Double weighted(ActionsFacade.OutcomeStats outcome, int days) {
        double sum = 0;
        long weight = 0;
        for (ActionsFacade.TypeOutcome type : outcome.byType()) {
            Double delta = switch (days) {
                case 30 -> type.avgRiskDelta30();
                case 60 -> type.avgRiskDelta60();
                default -> type.avgRiskDelta90();
            };
            if (delta != null && type.done() > 0) {
                sum += delta * type.done();
                weight += type.done();
            }
        }
        return weight == 0 ? null : BigDecimal.valueOf(sum / weight).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    private MetricsResponse.MetricDto retention(ActionsFacade.OutcomeStats outcome) {
        List<Map<String, Object>> groups = new ArrayList<>();
        for (ActionsFacade.GroupOutcome group : outcome.comparison()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("group", group.group());
            row.put("title", group.title());
            row.put("size", group.size());
            row.put("retention6m", group.retention6m());
            row.put("retention12m", group.retention12m());
            groups.add(row);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("groups", groups);
        details.put("disclaimer", outcome.disclaimer());
        return new MetricsResponse.MetricDto(
                "MET-BIZ-3",
                "Удержание: с действием и без",
                groups.size(),
                "групп сравнения",
                details,
                groups.isEmpty() ? "Группы сравнения появятся после уходов и завершённых действий" : null);
    }

    private MetricsResponse.MetricDto costs(UUID organizationId) {
        ActionsFacade.BudgetSummary budget = actionsFacade.budgetSummary(organizationId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("limit", budget.limit());
        details.put("reserved", budget.reserved());
        details.put("spent", budget.spent());
        details.put("remaining", budget.remaining());
        details.put("currency", budget.currency());
        details.put("overBudget", budget.overBudget());
        return new MetricsResponse.MetricDto(
                "MET-BIZ-4",
                "Затраты: израсходовано и зарезервировано",
                budget.spent(),
                budget.currency(),
                details,
                budget.limit().compareTo(BigDecimal.ZERO) == 0 ? "Бюджеты ещё не заданы" : null);
    }

    private MetricsResponse.MetricDto modelQuality(ActionsFacade.OutcomeStats outcome) {
        ActionsFacade.ModelQualityOutcome quality = outcome.modelQuality();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("exits", quality.exits());
        details.put("exitsWithHigh90d", quality.exitsWithHigh90d());
        details.put("highBeforeExitRate", quality.highBeforeExitRate());
        details.put("actionsWithFollowup", quality.actionsWithFollowup());
        details.put("avgRiskDelta90", quality.avgRiskDelta90());
        return new MetricsResponse.MetricDto(
                "MET-BIZ-5",
                "Качество модели",
                quality.highBeforeExitRate(),
                "доля ушедших с HIGH за 90 дней",
                details,
                quality.exits() == 0 ? "Уходов ещё не зафиксировано" : null);
    }

    private MetricsResponse.MetricDto costUnderRisk(UUID organizationId) {
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RISK_READ);
        BigDecimal cost = riskFacade.costUnderRisk(organizationId, visible);
        return new MetricsResponse.MetricDto(
                "MET-BIZ-6",
                "Стоимость под риском",
                cost,
                orgFacade.organization(organizationId).currency(),
                Map.of("employees", visible.size()),
                visible.isEmpty() ? "В области видимости нет сотрудников" : null);
    }
}
