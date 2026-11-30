package com.keepsense.reco;

import com.keepsense.reco.domain.RecoSegment;
import java.util.List;
import java.util.UUID;

/** Публичный интерфейс модуля {@code reco}. */
public interface RecoFacade {

    record RecoView(
            UUID employeeId,
            RecoSegment segment,
            String title,
            String text,
            List<String> suggestedActions,
            String suggestedRewardLevel,
            Double kpi,
            Integer riskScore,
            String riskLevel,
            java.time.Instant computedAt) {}

    /** Пересчитать рекомендацию сотрудника по текущему снимку риска и KPI (FR-REC-1). */
    RecoView refresh(UUID organizationId, UUID employeeId);

    RecoView refresh(UUID organizationId, UUID employeeId, UUID riskSnapshotId, Integer score, String level);

    java.util.Optional<RecoView> current(UUID organizationId, UUID employeeId);

    List<RecoView> list(UUID organizationId, java.util.Collection<UUID> employeeIds, RecoSegment segment);

    /**
     * Чистая функция матрицы 5.7 — вынесена для unit-тестов (без БД).
     *
     * @param level LOW/MEDIUM/HIGH/NONE
     * @param kpi KPI за месяц или null, если он не рассчитан
     */
    static RecoSegment segment(String level, Double kpi, int kpiHigh, int kpiMid) {
        boolean highKpi = kpi != null && kpi >= kpiHigh;
        boolean midKpi = kpi != null && kpi >= kpiMid && !highKpi;
        if ("NONE".equals(level)) {
            return highKpi ? RecoSegment.REWARD : RecoSegment.DATA_NEEDED;
        }
        if (kpi == null) {
            // KPI не рассчитан: решение принимаем по риску, данные о KPI помечаем как недостающие
            return switch (level) {
                case "HIGH" -> RecoSegment.SUPPORT_TALK;
                case "MEDIUM" -> RecoSegment.WATCH;
                default -> RecoSegment.NONE;
            };
        }
        return switch (level) {
            case "HIGH" -> highKpi ? RecoSegment.RETAIN_PRIORITY : midKpi ? RecoSegment.SUPPORT_TALK : RecoSegment.SUPPORT_PLAN;
            case "MEDIUM" -> highKpi ? RecoSegment.REWARD : RecoSegment.WATCH;
            default -> highKpi ? RecoSegment.REWARD : RecoSegment.NONE;
        };
    }
}
