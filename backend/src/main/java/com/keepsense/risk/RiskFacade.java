package com.keepsense.risk;

import com.keepsense.risk.domain.RiskAlgorithm;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.risk.domain.RiskSource;
import com.keepsense.risk.domain.RiskTrigger;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Публичный интерфейс модуля {@code risk} (правило 2 раздела 6.3). */
public interface RiskFacade {

    /** Полный снимок для карточки и радара. {@code factors} — топ-3 «повышающих» и топ-2 «снижающих». */
    record RiskView(
            UUID employeeId,
            UUID snapshotId,
            Instant computedAt,
            Integer score,
            RiskLevel level,
            Map<String, Double> features,
            Map<String, Boolean> measured,
            List<FactorView> factors,
            int coverage,
            RiskAlgorithm algorithm,
            String modelVersion,
            String dataOrigin,
            RiskSource source,
            RiskTrigger trigger,
            Integer trend30) {}

    record FactorView(String feature, double value, double baseline, double contributionPp, String direction) {}

    record SimulateResult(double probability, int score, RiskLevel level, List<FactorView> factors, RiskSource source) {}

    record RecalcJobView(UUID id, String status, int total, int processed, int failed, Instant createdAt, Instant finishedAt) {}

    Optional<RiskView> latest(UUID organizationId, UUID employeeId);

    Map<UUID, RiskView> latestFor(UUID organizationId, Collection<UUID> employeeIds);

    RiskView recalculate(UUID organizationId, UUID employeeId, RiskTrigger trigger);

    /** Массовый пересчёт (FR-RSK-2в): возвращает задачу, прогресс читается отдельно. */
    UUID recalculateAll(UUID organizationId, UUID actorUserId);

    RecalcJobView job(UUID organizationId, UUID jobId);

    SimulateResult simulate(UUID organizationId, UUID employeeId, Map<String, Double> overrides);

    /** История баллов для графика карточки: не более {@code limit} точек, старые → новые. */
    List<RiskView> history(UUID organizationId, UUID employeeId, int limit);

    /**
     * Снимки уровня HIGH за период — для групп сравнения «был HIGH, но без действия» (ТЗ 5.10, FR-OUT-3).
     * Возвращаются только снимки из переданного набора сотрудников, старые → новые.
     */
    record HighRiskEvent(UUID employeeId, Instant computedAt, int score) {}

    List<HighRiskEvent> highRiskSince(UUID organizationId, Instant since, Collection<UUID> employeeIds);

    /**
     * Ближайший снимок после момента {@code target} в пределах допуска — для последующих оценок 30/60/90 дней
     * (FR-ACT-8, 5.10). Если снимка в допуске нет, возвращается пусто: подставлять «что попало» нельзя.
     */
    Optional<RiskView> nearestAfter(UUID organizationId, UUID employeeId, Instant target, java.time.Duration tolerance);

    /** Стоимость под риском в области видимости (5.11). Только при наличии {@code salary.read}. */
    java.math.BigDecimal costUnderRisk(UUID organizationId, Collection<UUID> employeeIds);

    RiskAlgorithm activeAlgorithm(UUID organizationId);

    /** Изменение активного алгоритма (FR-RSK-3): аудит и опциональный пересчёт. */
    void selectAlgorithm(UUID organizationId, RiskAlgorithm algorithm, UUID actorUserId, boolean recalculate);

}
