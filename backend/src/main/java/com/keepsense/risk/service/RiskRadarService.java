package com.keepsense.risk.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.risk.domain.RiskSnapshot;
import com.keepsense.risk.domain.RiskSource;
import com.keepsense.risk.repo.RiskCurrentRepository;
import com.keepsense.risk.repo.RiskSnapshotRepository;
import com.keepsense.shared.ports.ActiveActionPort;
import com.keepsense.shared.ports.RecommendationPort;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.web.PageResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Радар рисков (FR-RSK-4): список в области видимости, тренд за 30 дней, главный фактор, рекомендация и
 * признак активного действия. Стоимость под риском считается в той же области видимости (FR-RSK-7).
 */
@Service
@Transactional(readOnly = true)
public class RiskRadarService {

    private final RiskCurrentRepository currentRepository;
    private final RiskSnapshotRepository snapshotRepository;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final ObjectProvider<RecommendationPort> recommendationPort;
    private final ObjectProvider<ActiveActionPort> activeActionPort;

    public RiskRadarService(
            RiskCurrentRepository currentRepository,
            RiskSnapshotRepository snapshotRepository,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            ObjectProvider<RecommendationPort> recommendationPort,
            ObjectProvider<ActiveActionPort> activeActionPort) {
        this.currentRepository = currentRepository;
        this.snapshotRepository = snapshotRepository;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.recommendationPort = recommendationPort;
        this.activeActionPort = activeActionPort;
    }

    public record RadarRow(
            UUID employeeId,
            String employeeName,
            String departmentName,
            String position,
            Integer score,
            RiskLevel level,
            Integer trend30,
            String topFactor,
            Integer coverage,
            String recommendationSegment,
            String recommendationText,
            boolean hasActiveAction,
            RiskSource source,
            Instant computedAt) {}

    public record RadarTotals(
            int high, int medium, int low, int none, int total, java.math.BigDecimal costUnderRisk) {}

    public record RadarResponse(PageResponse<RadarRow> rows, RadarTotals totals) {}

    public RadarResponse radar(
            UUID organizationId,
            Collection<UUID> visibleEmployeeIds,
            Set<RiskLevel> levels,
            UUID departmentId,
            Boolean hasActiveAction,
            String sort,
            int page,
            int size) {

        List<RiskSnapshot> latest = latestSnapshots(organizationId, visibleEmployeeIds);
        Map<UUID, RecommendationPort.Summary> recommendations = recommendations(organizationId, latest);
        Set<UUID> active = activeActions(organizationId, latest);

        List<RadarRow> rows = new ArrayList<>();
        for (RiskSnapshot snapshot : latest) {
            if (!levels.isEmpty() && !levels.contains(snapshot.getLevel())) {
                continue;
            }
            OrgFacade.EmployeeInfo employee =
                    orgFacade.findEmployee(organizationId, snapshot.getEmployeeId()).orElse(null);
            if (employee == null) {
                continue;
            }
            if (departmentId != null && !departmentId.equals(employee.departmentId())) {
                continue;
            }
            boolean hasAction = active.contains(snapshot.getEmployeeId());
            if (hasActiveAction != null && hasAction != hasActiveAction) {
                continue;
            }
            RecommendationPort.Summary summary = recommendations.get(snapshot.getEmployeeId());
            rows.add(new RadarRow(
                    snapshot.getEmployeeId(),
                    employee.fullName(),
                    null,
                    employee.position(),
                    snapshot.getScore() == null ? null : snapshot.getScore().intValue(),
                    snapshot.getLevel(),
                    trend30(organizationId, snapshot),
                    topFactor(snapshot),
                    (int) snapshot.getCoverage(),
                    summary == null ? null : summary.segment(),
                    summary == null ? null : summary.text(),
                    hasAction,
                    snapshot.getSource(),
                    snapshot.getComputedAt()));
        }

        Comparator<RadarRow> comparator = switch (sort == null ? "score,desc" : sort) {
            case "trend,desc" -> Comparator.comparing(
                    RadarRow::trend30, Comparator.nullsLast(Comparator.reverseOrder()));
            case "trend,asc" -> Comparator.comparing(
                    RadarRow::trend30, Comparator.nullsLast(Comparator.naturalOrder()));
            case "score,asc" -> Comparator.comparing(RadarRow::score, Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparing(RadarRow::score, Comparator.nullsLast(Comparator.reverseOrder()));
        };
        rows.sort(comparator);

        int from = Math.min(page * size, rows.size());
        int to = Math.min(from + size, rows.size());
        PageResponse<RadarRow> pageResponse = PageResponse.of(rows.subList(from, to), page, size, rows.size());

        int high = 0;
        int medium = 0;
        int low = 0;
        int none = 0;
        for (RiskSnapshot snapshot : latest) {
            switch (snapshot.getLevel()) {
                case HIGH -> high++;
                case MEDIUM -> medium++;
                case LOW -> low++;
                default -> none++;
            }
        }
        java.math.BigDecimal cost = accessPolicy.has(Permission.SALARY_READ)
                ? costUnderRisk(organizationId, latest)
                : null;
        return new RadarResponse(pageResponse, new RadarTotals(high, medium, low, none, latest.size(), cost));
    }

    private List<RiskSnapshot> latestSnapshots(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, RiskSnapshot> byEmployee = new HashMap<>();
        for (RiskSnapshot snapshot :
                snapshotRepository.findByOrganizationIdAndEmployeeIdInOrderByComputedAtDesc(organizationId, employeeIds)) {
            byEmployee.putIfAbsent(snapshot.getEmployeeId(), snapshot);
        }
        return new ArrayList<>(byEmployee.values());
    }

    private Map<UUID, RecommendationPort.Summary> recommendations(UUID organizationId, List<RiskSnapshot> snapshots) {
        RecommendationPort port = recommendationPort.getIfAvailable();
        if (port == null || snapshots.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = snapshots.stream().map(RiskSnapshot::getEmployeeId).toList();
        return port.currentFor(organizationId, ids);
    }

    private Set<UUID> activeActions(UUID organizationId, List<RiskSnapshot> snapshots) {
        ActiveActionPort port = activeActionPort.getIfAvailable();
        if (port == null || snapshots.isEmpty()) {
            return Set.of();
        }
        return port.withActiveAction(
                organizationId, snapshots.stream().map(RiskSnapshot::getEmployeeId).toList());
    }

    private Integer trend30(UUID organizationId, RiskSnapshot snapshot) {
        if (snapshot.getScore() == null) {
            return null;
        }
        return snapshotRepository
                .findFirstByEmployeeIdAndComputedAtLessThanEqualOrderByComputedAtDesc(
                        snapshot.getEmployeeId(), snapshot.getComputedAt().minus(java.time.Duration.ofDays(30)))
                .map(before -> before.getScore() == null ? null : snapshot.getScore() - before.getScore())
                .orElse(null);
    }

    private String topFactor(RiskSnapshot snapshot) {
        if (snapshot.getFactors() == null || !snapshot.getFactors().isArray() || snapshot.getFactors().isEmpty()) {
            return null;
        }
        return snapshot.getFactors().get(0).path("feature").asText(null);
    }

    private java.math.BigDecimal costUnderRisk(UUID organizationId, List<RiskSnapshot> snapshots) {
        Map<UUID, Integer> scores = new LinkedHashMap<>();
        snapshots.forEach(snapshot -> {
            if (snapshot.getScore() != null) {
                scores.put(snapshot.getEmployeeId(), snapshot.getScore().intValue());
            }
        });
        Map<String, Double> replacementMonths = Map.of("JUNIOR", 2.0, "MIDDLE", 3.0, "SENIOR", 5.0, "LEAD", 8.0);
        java.math.BigDecimal total = java.math.BigDecimal.ZERO;
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, scores.keySet())) {
            if (employee.salary() == null) {
                continue;
            }
            double months = replacementMonths.getOrDefault(employee.grade().name(), 3.0);
            java.math.BigDecimal replacement = employee.salary().multiply(java.math.BigDecimal.valueOf(months));
            total = total.add(replacement.multiply(java.math.BigDecimal.valueOf(scores.get(employee.id()))
                    .divide(java.math.BigDecimal.valueOf(100), 6, java.math.RoundingMode.HALF_UP)));
        }
        return total.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** Сводка для «Моей очереди»: сколько HIGH без действия в области видимости. */
    public long highWithoutAction(UUID organizationId, Collection<UUID> visibleEmployeeIds) {
        List<RiskSnapshot> latest = latestSnapshots(organizationId, visibleEmployeeIds);
        Set<UUID> active = activeActions(organizationId, latest);
        return latest.stream()
                .filter(snapshot -> snapshot.getLevel() == RiskLevel.HIGH)
                .filter(snapshot -> !active.contains(snapshot.getEmployeeId()))
                .count();
    }
}
