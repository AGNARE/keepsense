package com.keepsense.risk.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskAlgorithm;
import com.keepsense.risk.domain.RiskCurrent;
import com.keepsense.risk.domain.RiskRecalcJob;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.risk.domain.RiskSnapshot;
import com.keepsense.risk.domain.RiskSource;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.risk.domain.RulesScorer;
import com.keepsense.risk.ml.MlScoreContracts;
import com.keepsense.risk.ml.MlScoringClient;
import com.keepsense.risk.repo.RiskCurrentRepository;
import com.keepsense.risk.repo.RiskRecalcJobRepository;
import com.keepsense.risk.repo.RiskSnapshotRepository;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.settings.service.SettingsService;
import com.keepsense.signals.SignalsFacade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Оценка риска (ТЗ 4.6): признаки из {@code signals}, вероятность из ML, уровень по порогам организации,
 * факторы объяснения, снимки и материализованная ссылка на последний.
 */
@Service
@Transactional
public class RiskService implements RiskFacade {

    private static final Logger log = LoggerFactory.getLogger(RiskService.class);
    private static final int HISTORY_LIMIT = 30;
    private static final String RISK_ALGORITHM_KEY = "risk.algorithm";
    private static final Map<String, Double> REPLACEMENT_MONTHS = Map.of(
            "JUNIOR", 2.0,
            "MIDDLE", 3.0,
            "SENIOR", 5.0,
            "LEAD", 8.0);

    private final SignalsFacade signals;
    private final MlScoringClient mlClient;
    private final SettingsFacade settings;
    private final OrgFacade orgFacade;
    private final RiskSnapshotRepository snapshotRepository;
    private final RiskCurrentRepository currentRepository;
    private final RiskRecalcJobRepository jobRepository;
    private final AuditFacade auditFacade;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;
    private final org.springframework.beans.factory.ObjectProvider<RiskRecalcJobRunner> jobRunner;

    public RiskService(
            SignalsFacade signals,
            MlScoringClient mlClient,
            SettingsFacade settings,
            OrgFacade orgFacade,
            RiskSnapshotRepository snapshotRepository,
            RiskCurrentRepository currentRepository,
            RiskRecalcJobRepository jobRepository,
            AuditFacade auditFacade,
            ApplicationEventPublisher events,
            ObjectMapper objectMapper,
            org.springframework.beans.factory.ObjectProvider<RiskRecalcJobRunner> jobRunner) {
        this.signals = signals;
        this.mlClient = mlClient;
        this.settings = settings;
        this.orgFacade = orgFacade;
        this.snapshotRepository = snapshotRepository;
        this.currentRepository = currentRepository;
        this.jobRepository = jobRepository;
        this.auditFacade = auditFacade;
        this.events = events;
        this.objectMapper = objectMapper;
        this.jobRunner = jobRunner;
    }

    @Override
    public RiskView recalculate(UUID organizationId, UUID employeeId, RiskTrigger trigger) {
        SignalsFacade.SignalSnapshotView signal = signals.computeNow(organizationId, employeeId);
        SettingsFacade.RiskSettings riskSettings = settings.risk(organizationId);
        boolean insufficient = signal.coverage() < riskSettings.minCoverage();

        Integer score = null;
        RiskLevel level = RiskLevel.NONE;
        List<FactorView> factors = List.of();
        RiskSource source = RiskSource.FALLBACK;
        String modelVersion = null;
        String dataOrigin = null;

        if (!insufficient) {
            RiskAlgorithm algorithm = RiskAlgorithm.fromCode(riskSettings.algorithm());
            try {
                MlScoreContracts.ScoreResponse response =
                        mlClient.score(algorithm.name(), List.of(new MlScoreContracts.ScoreItem(
                                employeeId.toString(), new LinkedHashMap<>(signal.features()))));
                MlScoreContracts.ScoreResult result = response.results().isEmpty()
                        ? null
                        : response.results().getFirst();
                if (result == null) {
                    throw new MlScoringClient.MlUnavailable("пустой результат", null);
                }
                score = (int) Math.round(result.probability() * 100);
                level = RiskLevel.of(score, riskSettings.lowThreshold(), riskSettings.highThreshold());
                factors = topFactors(result.factors());
                source = RiskSource.ML;
                modelVersion = response.model() == null ? null : response.model().version();
                dataOrigin = response.model() == null ? null : response.model().dataOrigin();
            } catch (MlScoringClient.MlUnavailable unavailable) {
                log.warn(
                        "ML недоступен ({}), использую RULES для сотрудника {}", unavailable.reason(), employeeId);
                Map<String, Double> rulesContributions = RulesScorer.contributions(signal.features());
                double probability = RulesScorer.probability(signal.features());
                score = (int) Math.round(probability * 100);
                level = RiskLevel.of(score, riskSettings.lowThreshold(), riskSettings.highThreshold());
                factors = topFactorsFromMap(signal.features(), rulesContributions);
                source = RiskSource.FALLBACK;
                modelVersion = "rules-1.0";
                dataOrigin = "SYNTHETIC";
            }
        }

        RiskSnapshot snapshot = new RiskSnapshot();
        snapshot.setOrganizationId(organizationId);
        snapshot.setEmployeeId(employeeId);
        snapshot.setComputedAt(Instant.now());
        snapshot.setScore(score == null ? null : score.shortValue());
        snapshot.setLevel(level);
        snapshot.setFeatures(objectMapper.valueToTree(signal.features()));
        snapshot.setFactors(objectMapper.valueToTree(factors));
        snapshot.setCoverage((short) signal.coverage());
        snapshot.setAlgorithm(RiskAlgorithm.fromCode(riskSettings.algorithm()));
        snapshot.setModelVersion(modelVersion);
        snapshot.setDataOrigin(dataOrigin);
        snapshot.setSource(source);
        snapshot.setFeatureSchemaVersion((short) SignalsFacade.FEATURE_SCHEMA_VERSION);
        snapshot.setTrigger(trigger);
        RiskSnapshot saved = snapshotRepository.save(snapshot);

        RiskCurrent current = currentRepository.findByEmployeeId(employeeId).orElseGet(RiskCurrent::new);
        current.setEmployeeId(employeeId);
        current.setOrganizationId(organizationId);
        current.setSnapshotId(saved.getId());
        current.setLevel(level);
        current.setScore(score == null ? null : score.shortValue());
        current.setUpdatedAt(Instant.now());
        currentRepository.save(current);

        events.publishEvent(new Events.RiskRecalculated(organizationId, java.util.Set.of(employeeId)));
        return toView(saved, trend(employeeId, score));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RiskView> latest(UUID organizationId, UUID employeeId) {
        return snapshotRepository
                .findFirstByOrganizationIdAndEmployeeIdOrderByComputedAtDesc(organizationId, employeeId)
                .map(snapshot -> toView(snapshot, trend(employeeId, snapshot.getScore() == null ? null : snapshot.getScore().intValue())));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RiskView> latestFor(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, RiskSnapshot> latest = new HashMap<>();
        for (RiskSnapshot snapshot :
                snapshotRepository.findByOrganizationIdAndEmployeeIdInOrderByComputedAtDesc(organizationId, employeeIds)) {
            latest.putIfAbsent(snapshot.getEmployeeId(), snapshot);
        }
        Map<UUID, RiskView> result = new LinkedHashMap<>();
        latest.forEach((employeeId, snapshot) -> result.put(
                employeeId,
                toView(snapshot, trend(employeeId, snapshot.getScore() == null ? null : snapshot.getScore().intValue()))));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<RiskView> history(UUID organizationId, UUID employeeId, int limit) {
        int size = limit <= 0 ? HISTORY_LIMIT : Math.min(limit, 90);
        List<RiskSnapshot> snapshots = snapshotRepository.findTop30ByEmployeeIdOrderByComputedAtDesc(employeeId);
        List<RiskView> views = new ArrayList<>();
        for (RiskSnapshot snapshot : snapshots) {
            if (!snapshot.getOrganizationId().equals(organizationId)) {
                continue;
            }
            views.add(toView(snapshot, null));
            if (views.size() >= size) {
                break;
            }
        }
        return views.reversed();
    }

    @Override
    @Transactional(readOnly = true)
    public List<HighRiskEvent> highRiskSince(UUID organizationId, Instant since, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return List.of();
        }
        return snapshotRepository
                .findByOrganizationIdAndLevelAndComputedAtGreaterThanEqualAndEmployeeIdInOrderByComputedAtAsc(
                        organizationId, RiskLevel.HIGH, since, employeeIds)
                .stream()
                .map(snapshot -> new HighRiskEvent(
                        snapshot.getEmployeeId(),
                        snapshot.getComputedAt(),
                        snapshot.getScore() == null ? 0 : snapshot.getScore().intValue()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RiskView> nearestAfter(UUID organizationId, UUID employeeId, Instant target, Duration tolerance) {
        if (target == null) {
            return Optional.empty();
        }
        return snapshotRepository
                .findFirstByOrganizationIdAndEmployeeIdAndComputedAtGreaterThanEqualOrderByComputedAtAsc(
                        organizationId, employeeId, target)
                .filter(snapshot -> tolerance == null || snapshot.getComputedAt().isBefore(target.plus(tolerance)))
                .map(snapshot -> toView(snapshot, null));
    }

    @Override
    public void selectAlgorithm(UUID organizationId, RiskAlgorithm algorithm, UUID actorUserId, boolean recalculate) {
        settings.update(
                organizationId,
                RISK_ALGORITHM_KEY,
                objectMapper.getNodeFactory().textNode(algorithm.name()),
                actorUserId);
        auditFacade.record(
                organizationId,
                actorUserId,
                AuditEventType.MODEL_SELECTED,
                "settings",
                RISK_ALGORITHM_KEY,
                Map.of("algorithm", algorithm.name(), "recalculate", recalculate));
        if (recalculate) {
            List<UUID> employees = orgFacade.activeEmployeeIds(organizationId);
            for (UUID employeeId : employees) {
                try {
                    recalculate(organizationId, employeeId, RiskTrigger.SETTINGS);
                } catch (RuntimeException e) {
                    log.warn("Пересчёт после смены алгоритма не удался для {}: {}", employeeId, e.getMessage());
                }
            }
        }
    }

    /** Паспорта моделей из ML-сервиса для экрана «Модель» (FR-RSK-3, BR-RISK-6). */
    @Transactional(readOnly = true)
    public List<MlScoreContracts.ModelCard> modelCards() {
        return mlClient.models();
    }

    @Override
    @Transactional(readOnly = true)
    public RiskAlgorithm activeAlgorithm(UUID organizationId) {
        return RiskAlgorithm.fromCode(settings.risk(organizationId).algorithm());
    }

    @Override
    @Transactional(readOnly = true)
    public SimulateResult simulate(UUID organizationId, UUID employeeId, Map<String, Double> overrides) {
        SignalsFacade.SignalSnapshotView signal = signals
                .latest(organizationId, employeeId)
                .orElseGet(() -> signals.computeNow(organizationId, employeeId));
        Map<String, Double> features = new LinkedHashMap<>(signal.features());
        overrides.forEach((feature, value) -> {
            if (RulesScorer.FEATURES.contains(feature) && value != null) {
                features.put(feature, value);
            }
        });
        SettingsFacade.RiskSettings riskSettings = settings.risk(organizationId);
        RiskAlgorithm algorithm = RiskAlgorithm.fromCode(riskSettings.algorithm());

        List<FactorView> factors;
        double probability;
        RiskSource source;
        try {
            MlScoreContracts.ScoreResponse response = mlClient.score(
                    algorithm.name(),
                    List.of(new MlScoreContracts.ScoreItem(employeeId.toString(), features)));
            MlScoreContracts.ScoreResult result = response.results().getFirst();
            probability = result.probability();
            factors = topFactors(result.factors());
            source = RiskSource.ML;
        } catch (MlScoringClient.MlUnavailable unavailable) {
            probability = RulesScorer.probability(features);
            factors = topFactorsFromMap(features, RulesScorer.contributions(features));
            source = RiskSource.FALLBACK;
        }
        int score = (int) Math.round(probability * 100);
        return new SimulateResult(
                probability,
                score,
                RiskLevel.of(score, riskSettings.lowThreshold(), riskSettings.highThreshold()),
                factors,
                source);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal costUnderRisk(UUID organizationId, Collection<UUID> employeeIds) {
        Map<UUID, RiskView> latest = latestFor(organizationId, employeeIds);
        BigDecimal total = BigDecimal.ZERO;
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, employeeIds)) {
            RiskView view = latest.get(employee.id());
            if (view == null || view.score() == null || employee.salary() == null) {
                continue;
            }
            double months = REPLACEMENT_MONTHS.getOrDefault(employee.grade().name(), 3.0);
            BigDecimal replacementCost = employee.salary().multiply(BigDecimal.valueOf(months));
            BigDecimal probability = BigDecimal.valueOf(view.score()).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
            total = total.add(replacementCost.multiply(probability));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private Integer trend(UUID employeeId, Integer currentScore) {
        if (currentScore == null) {
            return null;
        }
        Optional<RiskSnapshot> before = snapshotRepository
                .findFirstByEmployeeIdAndComputedAtLessThanEqualOrderByComputedAtDesc(
                        employeeId, Instant.now().minus(Duration.ofDays(30)));
        return before.map(snapshot -> snapshot.getScore() == null ? null : currentScore - snapshot.getScore())
                .orElse(null);
    }

    private List<FactorView> topFactors(List<MlScoreContracts.Factor> factors) {
        List<FactorView> views = factors.stream()
                .map(factor -> new FactorView(
                        factor.feature(),
                        factor.value(),
                        factor.baseline(),
                        factor.contributionPp(),
                        factor.direction()))
                .toList();
        return selectTop(views);
    }

    private List<FactorView> topFactorsFromMap(Map<String, Double> features, Map<String, Double> contributions) {
        List<FactorView> views = contributions.entrySet().stream()
                .map(entry -> new FactorView(
                        entry.getKey(),
                        features.getOrDefault(entry.getKey(), 0.0),
                        RulesScorer.BASELINES.getOrDefault(entry.getKey(), 0.0),
                        entry.getValue(),
                        RulesScorer.direction(entry.getValue())))
                .toList();
        return selectTop(views);
    }

    /** Топ-3 повышающих и топ-2 снижающих (ТЗ 9.5): остальные сохраняются в снимке, но не показываются. */
    private List<FactorView> selectTop(List<FactorView> factors) {
        List<FactorView> up = factors.stream()
                .filter(factor -> factor.contributionPp() > 0)
                .sorted(Comparator.comparingDouble(FactorView::contributionPp).reversed())
                .limit(3)
                .toList();
        List<FactorView> down = factors.stream()
                .filter(factor -> factor.contributionPp() <= 0)
                .sorted(Comparator.comparingDouble(FactorView::contributionPp))
                .limit(2)
                .toList();
        List<FactorView> result = new ArrayList<>(up);
        result.addAll(down);
        return result;
    }

    @SuppressWarnings("unchecked")
    private RiskView toView(RiskSnapshot snapshot, Integer trend) {
        Map<String, Double> features = objectMapper.convertValue(snapshot.getFeatures(), Map.class);
        List<FactorView> factors = snapshot.getFactors() == null
                ? List.of()
                : objectMapper.convertValue(
                        snapshot.getFactors(),
                        objectMapper.getTypeFactory().constructCollectionType(List.class, FactorView.class));
        return new RiskView(
                snapshot.getEmployeeId(),
                snapshot.getId(),
                snapshot.getComputedAt(),
                snapshot.getScore() == null ? null : snapshot.getScore().intValue(),
                snapshot.getLevel(),
                features,
                Map.of(),
                factors,
                snapshot.getCoverage(),
                snapshot.getAlgorithm(),
                snapshot.getModelVersion(),
                snapshot.getDataOrigin(),
                snapshot.getSource(),
                snapshot.getTrigger(),
                trend);
    }

    @Override
    public UUID recalculateAll(UUID organizationId, UUID actorUserId) {
        List<UUID> employeeIds = orgFacade.activeEmployeeIds(organizationId);
        RiskRecalcJob job = new RiskRecalcJob();
        job.setOrganizationId(organizationId);
        job.setStatus(RiskRecalcJob.Status.QUEUED);
        job.setTotal(employeeIds.size());
        job.setCreatedBy(actorUserId);
        RiskRecalcJob saved = jobRepository.save(job);
        auditFacade.record(
                organizationId,
                actorUserId,
                AuditEventType.RISK_RECALCULATED,
                "risk",
                saved.getId().toString(),
                Map.of("employees", employeeIds.size()));
        RiskRecalcJobRunner runner = jobRunner.getIfAvailable();
        if (runner == null) {
            throw new ApiException(ApiErrorCode.INTERNAL_ERROR, "Планировщик пересчёта недоступен");
        }
        runner.run(saved.getId(), organizationId, employeeIds);
        return saved.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public RecalcJobView job(UUID organizationId, UUID jobId) {
        RiskRecalcJob job = jobRepository
                .findByIdAndOrganizationId(jobId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Задача пересчёта не найдена"));
        return new RecalcJobView(
                job.getId(),
                job.getStatus().name(),
                job.getTotal(),
                job.getProcessed(),
                job.getFailed(),
                job.getCreatedAt(),
                job.getFinishedAt());
    }
    /** Для тестов и диагностики: пересчёт без публикации событий (используется симулятором). */
    public JsonNode featuresOf(UUID employeeId) {
        return snapshotRepository
                .findFirstByEmployeeIdOrderByComputedAtDesc(employeeId)
                .map(RiskSnapshot::getFeatures)
                .orElse(null);
    }

    RiskView recalculateOrThrow(UUID organizationId, UUID employeeId) {
        try {
            return recalculate(organizationId, employeeId, RiskTrigger.MANUAL);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ApiException(ApiErrorCode.INTERNAL_ERROR, "Не удалось рассчитать риск: " + e.getMessage());
        }
    }
}
