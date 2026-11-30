package com.keepsense.settings.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.config.CacheConfig;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.settings.domain.OrganizationSetting;
import com.keepsense.settings.repo.OrganizationSettingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Настройки организации: значения по умолчанию из конфигурации, переопределения — в БД (FR-SET-1, FR-SET-2). */
@Service
@Transactional
public class SettingsService implements SettingsFacade {

    public static final String RISK_LOW = "risk.lowThreshold";
    public static final String RISK_HIGH = "risk.highThreshold";
    public static final String RISK_MIN_COVERAGE = "risk.minCoverage";
    public static final String RISK_ALGORITHM = "risk.algorithm";
    public static final String KPI_WEIGHT_TIME = "kpi.weightTime";
    public static final String KPI_WEIGHT_REOPEN = "kpi.weightReopen";
    public static final String KPI_WEIGHT_RATING = "kpi.weightRating";
    public static final String RECO_KPI_HIGH = "reco.kpiHigh";
    public static final String RECO_KPI_MID = "reco.kpiMid";
    public static final String REWARD_LEVEL_S = "rewards.levelSPct";
    public static final String REWARD_LEVEL_M = "rewards.levelMPct";
    public static final String REWARD_LEVEL_L = "rewards.levelLPct";
    public static final String REWARD_MAX_BONUS = "rewards.maxBonusPct";
    public static final String REWARD_RETENTION_MULTIPLIER = "rewards.retentionMultiplier";
    public static final String REWARD_HR_LIMIT = "rewards.hrApprovalLimit";
    public static final String ACTION_SLA_REMINDER = "actions.slaReminderHours";
    public static final String ACTION_SLA_ESCALATION = "actions.slaEscalationBusinessDays";
    public static final String SURVEY_MIN_GROUP = "surveys.minGroupSize";
    public static final String DATA_USAGE_NOTICE = "org.dataUsageNotice";

    private static final String DEFAULT_NOTICE =
            "Ответы используются для расчёта признака «удовлетворённость» и агрегированных показателей. "
                    + "Индивидуальные ответы не показываются руководителю в интерфейсе. Оценка не применяется для наказаний.";

    private static final List<String> KEYS = List.of(
            RISK_LOW,
            RISK_HIGH,
            RISK_MIN_COVERAGE,
            RISK_ALGORITHM,
            KPI_WEIGHT_TIME,
            KPI_WEIGHT_REOPEN,
            KPI_WEIGHT_RATING,
            RECO_KPI_HIGH,
            RECO_KPI_MID,
            REWARD_LEVEL_S,
            REWARD_LEVEL_M,
            REWARD_LEVEL_L,
            REWARD_MAX_BONUS,
            REWARD_RETENTION_MULTIPLIER,
            REWARD_HR_LIMIT,
            ACTION_SLA_REMINDER,
            ACTION_SLA_ESCALATION,
            SURVEY_MIN_GROUP,
            DATA_USAGE_NOTICE);

    private final OrganizationSettingRepository repository;
    private final AppProperties properties;
    private final AuditFacade auditFacade;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;

    public SettingsService(
            OrganizationSettingRepository repository,
            AppProperties properties,
            AuditFacade auditFacade,
            ApplicationEventPublisher events,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.properties = properties;
        this.auditFacade = auditFacade;
        this.events = events;
        this.objectMapper = objectMapper;
    }

    @Cacheable(cacheNames = CacheConfig.ORGANIZATION_SETTINGS, key = "#organizationId")
    public Map<String, JsonNode> stored(UUID organizationId) {
        Map<String, JsonNode> result = new HashMap<>();
        for (OrganizationSetting setting : repository.findByOrganizationId(organizationId)) {
            result.put(setting.getKey(), setting.getValue());
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, JsonNode> all(UUID organizationId) {
        Map<String, JsonNode> merged = new LinkedHashMap<>();
        Map<String, JsonNode> stored = stored(organizationId);
        for (String key : KEYS) {
            merged.put(key, stored.getOrDefault(key, defaultValue(key)));
        }
        return merged;
    }

    private JsonNode defaultValue(String key) {
        AppProperties.Risk risk = properties.getRisk();
        AppProperties.Kpi kpi = properties.getKpi();
        AppProperties.Reco reco = properties.getReco();
        AppProperties.Rewards rewards = properties.getRewards();
        AppProperties.Actions actions = properties.getActions();
        AppProperties.Surveys surveys = properties.getSurveys();
        return switch (key) {
            case RISK_LOW -> IntNode.valueOf(risk.getLowThreshold());
            case RISK_HIGH -> IntNode.valueOf(risk.getHighThreshold());
            case RISK_MIN_COVERAGE -> IntNode.valueOf(risk.getMinCoverage());
            case RISK_ALGORITHM -> TextNode.valueOf(risk.getDefaultAlgorithm());
            case KPI_WEIGHT_TIME -> DecimalNode.valueOf(BigDecimal.valueOf(kpi.getWeightTime()));
            case KPI_WEIGHT_REOPEN -> DecimalNode.valueOf(BigDecimal.valueOf(kpi.getWeightReopen()));
            case KPI_WEIGHT_RATING -> DecimalNode.valueOf(BigDecimal.valueOf(kpi.getWeightRating()));
            case RECO_KPI_HIGH -> IntNode.valueOf(reco.getKpiHigh());
            case RECO_KPI_MID -> IntNode.valueOf(reco.getKpiMid());
            case REWARD_LEVEL_S -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getLevelSPct()));
            case REWARD_LEVEL_M -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getLevelMPct()));
            case REWARD_LEVEL_L -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getLevelLPct()));
            case REWARD_MAX_BONUS -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getMaxBonusPct()));
            case REWARD_RETENTION_MULTIPLIER -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getRetentionMultiplier()));
            case REWARD_HR_LIMIT -> DecimalNode.valueOf(BigDecimal.valueOf(rewards.getHrApprovalLimit()));
            case ACTION_SLA_REMINDER -> IntNode.valueOf(actions.getSlaReminderHours());
            case ACTION_SLA_ESCALATION -> IntNode.valueOf(actions.getSlaEscalationBusinessDays());
            case SURVEY_MIN_GROUP -> IntNode.valueOf(surveys.getMinGroupSize());
            case DATA_USAGE_NOTICE -> TextNode.valueOf(DEFAULT_NOTICE);
            default -> BooleanNode.FALSE;
        };
    }

    private JsonNode value(UUID organizationId, String key) {
        return stored(organizationId).getOrDefault(key, defaultValue(key));
    }

    @Override
    @Transactional(readOnly = true)
    public RiskSettings risk(UUID organizationId) {
        return new RiskSettings(
                value(organizationId, RISK_LOW).asInt(),
                value(organizationId, RISK_HIGH).asInt(),
                value(organizationId, RISK_MIN_COVERAGE).asInt(),
                value(organizationId, RISK_ALGORITHM).asText());
    }

    @Override
    @Transactional(readOnly = true)
    public KpiSettings kpi(UUID organizationId) {
        return new KpiSettings(
                value(organizationId, KPI_WEIGHT_TIME).asDouble(),
                value(organizationId, KPI_WEIGHT_REOPEN).asDouble(),
                value(organizationId, KPI_WEIGHT_RATING).asDouble());
    }

    @Override
    @Transactional(readOnly = true)
    public RecoSettings reco(UUID organizationId) {
        return new RecoSettings(
                value(organizationId, RECO_KPI_HIGH).asInt(), value(organizationId, RECO_KPI_MID).asInt());
    }

    @Override
    @Transactional(readOnly = true)
    public RewardSettings rewards(UUID organizationId) {
        return new RewardSettings(
                decimal(organizationId, REWARD_LEVEL_S),
                decimal(organizationId, REWARD_LEVEL_M),
                decimal(organizationId, REWARD_LEVEL_L),
                decimal(organizationId, REWARD_MAX_BONUS),
                decimal(organizationId, REWARD_RETENTION_MULTIPLIER),
                decimal(organizationId, REWARD_HR_LIMIT));
    }

    @Override
    @Transactional(readOnly = true)
    public ActionSettings actions(UUID organizationId) {
        return new ActionSettings(
                value(organizationId, ACTION_SLA_REMINDER).asInt(),
                value(organizationId, ACTION_SLA_ESCALATION).asInt());
    }

    @Override
    @Transactional(readOnly = true)
    public SurveySettings surveys(UUID organizationId) {
        return new SurveySettings(value(organizationId, SURVEY_MIN_GROUP).asInt());
    }

    @Override
    @Transactional(readOnly = true)
    public String dataUsageNotice(UUID organizationId) {
        return value(organizationId, DATA_USAGE_NOTICE).asText(DEFAULT_NOTICE);
    }

    private BigDecimal decimal(UUID organizationId, String key) {
        return value(organizationId, key).decimalValue().setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.ORGANIZATION_SETTINGS, key = "#organizationId")
    public void update(UUID organizationId, String key, JsonNode value, UUID actorUserId) {
        if (!KEYS.contains(key)) {
            throw ApiException.validation("key", "Неизвестная настройка");
        }
        validate(key, value);
        JsonNode previous = stored(organizationId).get(key);
        OrganizationSetting setting = repository
                .findByOrganizationIdAndKey(organizationId, key)
                .orElseGet(() -> {
                    OrganizationSetting created = new OrganizationSetting();
                    created.setOrganizationId(organizationId);
                    created.setKey(key);
                    return created;
                });
        setting.setValue(value);
        setting.setUpdatedBy(actorUserId);
        repository.save(setting);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("key", key);
        details.put("old", previous == null ? null : previous.toString());
        details.put("new", value.toString());
        auditFacade.record(organizationId, actorUserId, AuditEventType.SETTINGS_CHANGED, "settings", key, details);
        events.publishEvent(new Events.SettingsChanged(organizationId));
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.ORGANIZATION_SETTINGS, key = "#organizationId")
    public void reset(UUID organizationId, String key) {
        repository.findByOrganizationIdAndKey(organizationId, key).ifPresent(repository::delete);
    }

    private void validate(String key, JsonNode value) {
        switch (key) {
            case RISK_LOW -> requireRange(key, value, 1, 98);
            case RISK_HIGH -> requireRange(key, value, 2, 99);
            case RISK_MIN_COVERAGE -> requireRange(key, value, 1, 7);
            case KPI_WEIGHT_TIME, KPI_WEIGHT_REOPEN, KPI_WEIGHT_RATING -> requireRange(key, value, 0, 1);
            case RECO_KPI_HIGH, RECO_KPI_MID -> requireRange(key, value, 0, 100);
            case REWARD_LEVEL_S, REWARD_LEVEL_M, REWARD_LEVEL_L, REWARD_MAX_BONUS -> requireRange(key, value, 0, 100);
            case REWARD_RETENTION_MULTIPLIER -> requireRange(key, value, 1.0, 1.5);
            case REWARD_HR_LIMIT -> requireRange(key, value, 0, 1_000_000_000);
            case ACTION_SLA_REMINDER, ACTION_SLA_ESCALATION -> requireRange(key, value, 1, 720);
            case SURVEY_MIN_GROUP -> requireRange(key, value, 1, 50);
            case RISK_ALGORITHM -> {
                String algorithm = value.asText();
                if (!List.of("LOGREG", "RANDOM_FOREST", "GRADIENT_BOOSTING", "RULES").contains(algorithm)) {
                    throw ApiException.validation("value", "Неизвестный алгоритм");
                }
            }
            case DATA_USAGE_NOTICE -> {
                if (value.asText().length() < 20 || value.asText().length() > 4000) {
                    throw ApiException.validation("value", "Текст должен быть от 20 до 4000 символов");
                }
            }
            default -> throw ApiException.validation("key", "Неизвестная настройка");
        }
        if (RISK_LOW.equals(key) || RISK_HIGH.equals(key)) {
            return; // сравнение порогов проверяется отдельно в RiskSettings
        }
    }

    private void requireRange(String key, JsonNode value, double min, double max) {
        if (!value.isNumber()) {
            throw ApiException.validation("value", "Ожидается число");
        }
        double number = value.asDouble();
        if (number < min || number > max) {
            throw new ApiException(
                    ApiErrorCode.VALIDATION_FAILED, "Значение вне допустимого диапазона: " + min + "…" + max);
        }
    }

    /** Проверка согласованности пары порогов (FR-SET-2: 0 < low < high < 100). */
    public void validateThresholds(int low, int high) {
        if (!(0 < low && low < high && high < 100)) {
            throw ApiException.validation("lowThreshold", "Должно выполняться 0 < низкий порог < высокий порог < 100");
        }
    }
}
