package com.keepsense.reco.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.reco.RecoFacade;
import com.keepsense.reco.domain.RecoSegment;
import com.keepsense.reco.domain.Recommendation;
import com.keepsense.reco.repo.RecommendationRepository;
import com.keepsense.risk.RiskFacade;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.ports.RecommendationPort;
import com.keepsense.signals.SignalsFacade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Рекомендации «риск × KPI» (ТЗ 4.7): сегмент, текст на русском, предлагаемые типы действий и драфт уровня
 * поощрения. Обновляются после пересчёта риска (FR-REC-1), читаются радаром через {@link RecommendationPort}.
 */
@Service
@Transactional
public class RecoService implements RecoFacade, RecommendationPort {

    private static final Map<RecoSegment, String> TITLES = Map.of(
            RecoSegment.RETAIN_PRIORITY, "Удерживать в приоритете",
            RecoSegment.SUPPORT_TALK, "Разговор и поддержка",
            RecoSegment.SUPPORT_PLAN, "План поддержки",
            RecoSegment.REWARD, "Поощрить",
            RecoSegment.WATCH, "Наблюдать",
            RecoSegment.NONE, "Без рекомендации",
            RecoSegment.DATA_NEEDED, "Дополнить данные");

    private static final Map<RecoSegment, String> TEXTS = Map.of(
            RecoSegment.RETAIN_PRIORITY,
                    "Сотрудник в зоне внимания и показывает высокий результат. Стоит обсудить перспективы и рассмотреть поощрение.",
            RecoSegment.SUPPORT_TALK,
                    "Повышенное внимание при среднем результате: рекомендуем встречу 1:1 и пересмотр нагрузки.",
            RecoSegment.SUPPORT_PLAN,
                    "Повышенное внимание при низком результате: план поддержки — встреча 1:1, наставник, обучение. Премию не предлагаем.",
            RecoSegment.REWARD, "Результат высокий, уровень внимания низкий — есть повод поощрить.",
            RecoSegment.WATCH, "Заметных сигналов нет. Держим в наблюдении: решение по поощрению не требуется.",
            RecoSegment.NONE, "Данных достаточно, сигналов нет. Действий не требуется.",
            RecoSegment.DATA_NEEDED,
                    "Недостаточно данных для оценки. Дополните часы, оценку руководителя или ответ на пульс — тогда появится рекомендация.");

    private static final Map<RecoSegment, List<String>> ACTIONS = Map.of(
            RecoSegment.RETAIN_PRIORITY, List.of("Разговор 1:1 о перспективах", "BONUS"),
            RecoSegment.SUPPORT_TALK, List.of("Разговор 1:1", "Пересмотр нагрузки"),
            RecoSegment.SUPPORT_PLAN, List.of("Наставник", "Обучение/сертификация"),
            RecoSegment.REWARD, List.of("BONUS"),
            RecoSegment.WATCH, List.of(),
            RecoSegment.NONE, List.of(),
            RecoSegment.DATA_NEEDED, List.of("Дополнить данные"));

    private final RecommendationRepository repository;
    private final RiskFacade riskFacade;
    private final SignalsFacade signalsFacade;
    private final SettingsFacade settingsFacade;
    private final ObjectMapper objectMapper;

    public RecoService(
            RecommendationRepository repository,
            RiskFacade riskFacade,
            SignalsFacade signalsFacade,
            SettingsFacade settingsFacade,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.riskFacade = riskFacade;
        this.signalsFacade = signalsFacade;
        this.settingsFacade = settingsFacade;
        this.objectMapper = objectMapper;
    }

    @Override
    public RecoView refresh(UUID organizationId, UUID employeeId) {
        Optional<RiskFacade.RiskView> risk = riskFacade.latest(organizationId, employeeId);
        return refresh(
                organizationId,
                employeeId,
                risk.map(RiskFacade.RiskView::snapshotId).orElse(null),
                risk.map(RiskFacade.RiskView::score).orElse(null),
                risk.map(view -> view.level().name()).orElse("NONE"));
    }

    @Override
    public RecoView refresh(UUID organizationId, UUID employeeId, UUID riskSnapshotId, Integer score, String level) {
        SettingsFacade.RecoSettings reco = settingsFacade.reco(organizationId);
        Double kpi = signalsFacade
                .kpi(organizationId, employeeId, YearMonth.now().minusMonths(1))
                .filter(SignalsFacade.KpiView::computed)
                .map(SignalsFacade.KpiView::kpi)
                .orElse(null);
        RecoSegment segment = RecoFacade.segment(level == null ? "NONE" : level, kpi, reco.kpiHigh(), reco.kpiMid());
        String rewardLevel = suggestedRewardLevel(segment, kpi);

        Map<String, Object> suggested = new LinkedHashMap<>();
        suggested.put("actions", ACTIONS.get(segment));
        if (rewardLevel != null) {
            suggested.put("rewardLevel", rewardLevel);
        }

        Recommendation recommendation = repository
                .findByEmployeeIdAndCurrentTrue(employeeId)
                .orElseGet(Recommendation::new);
        recommendation.setOrganizationId(organizationId);
        recommendation.setEmployeeId(employeeId);
        recommendation.setSegment(segment);
        recommendation.setSuggested(objectMapper.valueToTree(suggested));
        recommendation.setRiskSnapshotId(riskSnapshotId);
        recommendation.setKpi(kpi == null ? null : BigDecimal.valueOf(kpi));
        recommendation.setCurrent(true);
        recommendation.setComputedAt(Instant.now());
        repository.save(recommendation);

        return new RecoView(
                employeeId,
                segment,
                TITLES.get(segment),
                TEXTS.get(segment),
                ACTIONS.get(segment),
                rewardLevel,
                kpi,
                score,
                level,
                recommendation.getComputedAt());
    }

    /** Уровень поощрения по KPI (5.7): ≥ 90 → L, 75–89.99 → M, ниже → S. */
    static String suggestedRewardLevel(RecoSegment segment, Double kpi) {
        if (kpi == null || segment == RecoSegment.NONE || segment == RecoSegment.WATCH
                || segment == RecoSegment.DATA_NEEDED) {
            return null;
        }
        if (kpi >= 90) {
            return "L";
        }
        if (kpi >= 75) {
            return "M";
        }
        return "S";
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecoView> current(UUID organizationId, UUID employeeId) {
        return repository.findByEmployeeIdAndCurrentTrue(employeeId).map(this::toView);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecoView> list(UUID organizationId, Collection<UUID> employeeIds, RecoSegment segment) {
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        List<RecoView> result = new ArrayList<>();
        for (Recommendation recommendation :
                repository.findByOrganizationIdAndEmployeeIdInAndCurrentTrue(organizationId, employeeIds)) {
            if (segment == null || recommendation.getSegment() == segment) {
                result.add(toView(recommendation));
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Summary> currentFor(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Summary> result = new LinkedHashMap<>();
        for (Recommendation recommendation :
                repository.findByOrganizationIdAndEmployeeIdInAndCurrentTrue(organizationId, employeeIds)) {
            result.put(
                    recommendation.getEmployeeId(),
                    new Summary(
                            recommendation.getSegment().name(),
                            TEXTS.get(recommendation.getSegment()),
                            ACTIONS.get(recommendation.getSegment()),
                            recommendation.getKpi() == null ? null : recommendation.getKpi().doubleValue()));
        }
        return result;
    }

    /** После пересчёта риска рекомендация пересчитывается автоматически (FR-REC-1). */
    @EventListener
    public void onRiskRecalculated(Events.RiskRecalculated event) {
        for (UUID employeeId : event.employeeIds()) {
            riskFacade
                    .latest(event.organizationId(), employeeId)
                    .ifPresent(view -> refresh(
                            event.organizationId(),
                            employeeId,
                            view.snapshotId(),
                            view.score(),
                            view.level().name()));
        }
    }

    private RecoView toView(Recommendation recommendation) {
        List<String> actions = new ArrayList<>();
        String rewardLevel = null;
        if (recommendation.getSuggested() != null) {
            recommendation.getSuggested().path("actions").forEach(node -> actions.add(node.asText()));
            if (recommendation.getSuggested().hasNonNull("rewardLevel")) {
                rewardLevel = recommendation.getSuggested().path("rewardLevel").asText();
            }
        }
        return new RecoView(
                recommendation.getEmployeeId(),
                recommendation.getSegment(),
                TITLES.get(recommendation.getSegment()),
                TEXTS.get(recommendation.getSegment()),
                actions,
                rewardLevel,
                recommendation.getKpi() == null ? null : recommendation.getKpi().doubleValue(),
                null,
                null,
                recommendation.getComputedAt());
    }
}
