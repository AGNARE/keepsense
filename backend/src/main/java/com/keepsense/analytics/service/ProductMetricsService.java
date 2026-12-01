package com.keepsense.analytics.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.actions.ActionsFacade;
import com.keepsense.analytics.api.MetricsResponse;
import com.keepsense.analytics.domain.AnalyticsEvent;
import com.keepsense.analytics.repo.AnalyticsEventRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.surveys.SurveysFacade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Продуктовые метрики (D-101, MET-PROD-1…8). Окно {@code ?from&to}, по умолчанию 30 дней.
 *
 * <p>Где данных нет, метрика возвращает 0 или {@code null} с пояснением в {@code note} — значения не выдумываются.
 */
@Service
@Transactional(readOnly = true)
public class ProductMetricsService {

    private final AnalyticsEventRepository events;
    private final OrgFacade orgFacade;
    private final ActionsFacade actionsFacade;
    private final SignalsFacade signalsFacade;
    private final SurveysFacade surveysFacade;
    private final RiskFacade riskFacade;
    private final CurrentUserProvider currentUserProvider;

    public ProductMetricsService(
            AnalyticsEventRepository events,
            OrgFacade orgFacade,
            ActionsFacade actionsFacade,
            SignalsFacade signalsFacade,
            SurveysFacade surveysFacade,
            RiskFacade riskFacade,
            CurrentUserProvider currentUserProvider) {
        this.events = events;
        this.orgFacade = orgFacade;
        this.actionsFacade = actionsFacade;
        this.signalsFacade = signalsFacade;
        this.surveysFacade = surveysFacade;
        this.riskFacade = riskFacade;
        this.currentUserProvider = currentUserProvider;
    }

    public MetricsResponse product(LocalDate from, LocalDate to) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        OrgFacade.OrgInfo organization = orgFacade.organization(organizationId);
        ZoneId zone = ZoneId.of(organization.timezone());
        LocalDate end = to == null ? LocalDate.now(zone) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end)) {
            throw ApiException.validation("from", "Начало окна позже конца");
        }
        Instant fromInstant = start.atStartOfDay(zone).toInstant();
        Instant toInstant = end.plusDays(1).atStartOfDay(zone).toInstant();

        List<MetricsResponse.MetricDto> metrics = new ArrayList<>();
        metrics.add(dauWau(organizationId, zone, end));
        metrics.add(organizationsWithAction(organizationId));
        metrics.add(timeToFirstAction(organization, zone));
        metrics.add(funnel(organizationId));
        metrics.add(pulseResponse(organizationId));
        metrics.add(coverage(organizationId));
        metrics.add(recommendationsUsed());
        metrics.add(clicksPerScenario(organizationId, fromInstant, toInstant));
        return new MetricsResponse(start.toString(), end.toString(), metrics);
    }

    private MetricsResponse.MetricDto dauWau(UUID organizationId, ZoneId zone, LocalDate today) {
        Instant todayStart = today.atStartOfDay(zone).toInstant();
        Instant tomorrow = today.plusDays(1).atStartOfDay(zone).toInstant();
        Instant weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(zone)
                .toInstant();
        long dau = events.countDistinctUsers(organizationId, todayStart, tomorrow);
        long wau = events.countDistinctUsers(organizationId, weekStart, tomorrow);
        Map<String, Object> byRole = new LinkedHashMap<>();
        for (AnalyticsEventRepository.RoleUsers row : events.countDistinctUsersByRole(
                organizationId, todayStart, tomorrow)) {
            byRole.put(row.getRole() == null ? "UNKNOWN" : row.getRole(), row.getUsers());
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("dau", dau);
        details.put("wau", wau);
        details.put("byRole", byRole);
        return new MetricsResponse.MetricDto(
                "MET-PROD-1",
                "DAU/WAU по ролям",
                dau,
                "пользователей",
                details,
                dau == 0 ? "Клиентские события ещё не поступали — отправьте их через POST /events" : null);
    }

    private MetricsResponse.MetricDto organizationsWithAction(UUID organizationId) {
        long total = actionsFacade.totalActions(organizationId);
        int organizations = orgFacade.findOrganization().isPresent() ? 1 : 0;
        double share = organizations == 0 ? 0.0 : (total > 0 ? 1.0 : 0.0);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("organizations", organizations);
        details.put("withAction", total > 0 ? 1 : 0);
        details.put("actions", total);
        return new MetricsResponse.MetricDto(
                "MET-PROD-2",
                "Доля компаний, дошедших до первого действия",
                share,
                "доля",
                details,
                "MVP — одна организация на инсталляцию (16.1), поэтому знаменатель равен 1");
    }

    private MetricsResponse.MetricDto timeToFirstAction(OrgFacade.OrgInfo organization, ZoneId zone) {
        Optional<Instant> first = actionsFacade.firstActionAt(organization.id());
        if (first.isEmpty() || organization.createdAt() == null) {
            return new MetricsResponse.MetricDto(
                    "MET-PROD-3",
                    "Time-to-first-action",
                    0,
                    "ч",
                    Map.of("actions", 0),
                    "Действий ещё не создавали — метрика появится после первого действия");
        }
        double hours = BigDecimal.valueOf(
                        Duration.between(organization.createdAt(), first.get()).toMinutes() / 60.0)
                .setScale(1, RoundingMode.HALF_UP)
                .doubleValue();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("organizationCreatedAt", organization.createdAt().toString());
        details.put("firstActionAt", first.get().toString());
        details.put("hours", hours);
        return new MetricsResponse.MetricDto("MET-PROD-3", "Time-to-first-action", hours, "ч", details, null);
    }

    private MetricsResponse.MetricDto funnel(UUID organizationId) {
        List<UUID> ids = orgFacade.activeEmployeeIds(organizationId);
        Map<UUID, RiskFacade.RiskView> risk = ids.isEmpty() ? Map.of() : riskFacade.latestFor(organizationId, ids);
        long high = risk.values().stream().filter(view -> view.level() == RiskLevel.HIGH).count();
        Set<UUID> withAction = actionsFacade.withActiveAction(organizationId, ids);
        long highWithAction = risk.values().stream()
                .filter(view -> view.level() == RiskLevel.HIGH)
                .filter(view -> withAction.contains(view.employeeId()))
                .count();
        ActionsFacade.OutcomeBrief outcome = actionsFacade.outcomeBrief(organizationId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("high", high);
        details.put("highWithAction", highWithAction);
        details.put("actionsTotal", outcome.total());
        details.put("actionsDone", outcome.done());
        details.put("actionsClosedWithOutcomeRate", outcome.effectiveRate());
        double share = high == 0 ? 0.0 : BigDecimal.valueOf((double) highWithAction / high)
                .setScale(3, RoundingMode.HALF_UP)
                .doubleValue();
        return new MetricsResponse.MetricDto(
                "MET-PROD-4",
                "Воронка цикла",
                share,
                "доля HIGH с активным действием",
                details,
                high == 0 ? "Сотрудников с уровнем HIGH сейчас нет" : null);
    }

    private MetricsResponse.MetricDto pulseResponse(UUID organizationId) {
        Optional<SurveysFacade.RoundInfo> round = surveysFacade.openRound(organizationId);
        if (round.isEmpty()) {
            round = surveysFacade.recentRounds(organizationId, 1).stream().findFirst();
        }
        if (round.isEmpty()) {
            return new MetricsResponse.MetricDto(
                    "MET-PROD-5",
                    "Отклик на пульс",
                    0,
                    "доля",
                    Map.of("rounds", 0),
                    "Раундов пульса ещё не было");
        }
        SurveysFacade.RoundInfo info = round.get();
        double rate = info.invited() == 0 ? 0.0 : (double) info.responses() / info.invited();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("roundId", info.id().toString());
        details.put("responded", info.responses());
        details.put("invited", info.invited());
        details.put("averageIndex", info.averageIndex());
        return new MetricsResponse.MetricDto(
                "MET-PROD-5", "Отклик на пульс", BigDecimal.valueOf(rate).setScale(3, RoundingMode.HALF_UP).doubleValue(), "доля", details, null);
    }

    private MetricsResponse.MetricDto coverage(UUID organizationId) {
        List<UUID> ids = orgFacade.activeEmployeeIds(organizationId);
        SignalsFacade.CoverageSummary summary = signalsFacade.coverage(organizationId, ids);
        double share = summary.employees() == 0
                ? 0.0
                : BigDecimal.valueOf((double) summary.sufficient() / summary.employees())
                        .setScale(3, RoundingMode.HALF_UP)
                        .doubleValue();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("employees", summary.employees());
        details.put("sufficient", summary.sufficient());
        details.put("insufficient", summary.insufficient());
        details.put("averageCoverage", summary.averageCoverage());
        details.put("minCoverage", summary.minCoverage());
        return new MetricsResponse.MetricDto(
                "MET-PROD-6",
                "Покрытие данными",
                share,
                "доля с покрытием ≥ порога",
                details,
                summary.employees() == 0 ? "Активных сотрудников нет" : null);
    }

    private MetricsResponse.MetricDto recommendationsUsed() {
        return new MetricsResponse.MetricDto(
                "MET-PROD-7",
                "Использование рекомендаций",
                0,
                "доля",
                Map.of("recommendations", 0),
                "Связь «рекомендация → созданное действие» пока не хранится: метрика появится вместе с фиксацией источника действия");
    }

    private MetricsResponse.MetricDto clicksPerScenario(UUID organizationId, Instant from, Instant to) {
        List<AnalyticsEvent> found = events.findByOrganizationIdAndNameAndAtGreaterThanEqualAndAtLessThan(
                organizationId, "scenario_step", from, to);
        Map<String, List<Double>> clicksByScenario = new TreeMap<>();
        for (AnalyticsEvent event : found) {
            JsonNode properties = event.getProperties();
            if (properties == null || !properties.isObject()) {
                continue;
            }
            JsonNode clicks = properties.get("clicks");
            if (clicks == null || !clicks.isNumber()) {
                continue;
            }
            String scenario = properties.path("scenario").asText("—");
            clicksByScenario.computeIfAbsent(scenario, key -> new ArrayList<>()).add(clicks.asDouble());
        }
        Map<String, Object> details = new LinkedHashMap<>();
        clicksByScenario.forEach((scenario, values) -> details.put(scenario, median(values)));
        Double overall = clicksByScenario.values().stream().flatMap(List::stream).toList().isEmpty()
                ? null
                : median(clicksByScenario.values().stream().flatMap(List::stream).toList());
        return new MetricsResponse.MetricDto(
                "MET-PROD-8",
                "Правило трёх кликов",
                overall,
                "медиана кликов",
                details,
                overall == null ? "Клиентских событий scenario_step с числом кликов ещё нет" : null);
    }

    static Double median(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<Double> sorted = new ArrayList<>(values);
        sorted.sort(Double::compareTo);
        int size = sorted.size();
        double median = size % 2 == 1
                ? sorted.get(size / 2)
                : (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
        return BigDecimal.valueOf(median).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
