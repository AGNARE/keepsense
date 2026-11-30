package com.keepsense.settings;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Публичный интерфейс модуля {@code settings}: типизированный доступ к настройкам организации (FR-SET-1). */
public interface SettingsFacade {

    record RiskSettings(int lowThreshold, int highThreshold, int minCoverage, String algorithm) {}

    record KpiSettings(double weightTime, double weightReopen, double weightRating) {}

    record RecoSettings(int kpiHigh, int kpiMid) {}

    record RewardSettings(
            BigDecimal levelSPct,
            BigDecimal levelMPct,
            BigDecimal levelLPct,
            BigDecimal maxBonusPct,
            BigDecimal retentionMultiplier,
            BigDecimal hrApprovalLimit) {}

    record ActionSettings(int slaReminderHours, int slaEscalationBusinessDays) {}

    record SurveySettings(int minGroupSize) {}

    record CalendarSettings(short workDaysMask, BigDecimal workHoursPerDay) {}

    RiskSettings risk(UUID organizationId);

    KpiSettings kpi(UUID organizationId);

    RecoSettings reco(UUID organizationId);

    RewardSettings rewards(UUID organizationId);

    ActionSettings actions(UUID organizationId);

    SurveySettings surveys(UUID organizationId);

    /** Текст «как используются данные» с версией (FR-SRV-5). */
    String dataUsageNotice(UUID organizationId);

    /** Все настройки в виде плоской карты ключ → JSON-значение (для экрана настроек). */
    Map<String, JsonNode> all(UUID organizationId);

    /** Изменить настройку; ключ валидируется по реестру, изменение пишется в аудит (FR-SET-2). */
    void update(UUID organizationId, String key, JsonNode value, UUID actorUserId);

    /** Сброс к значениям по умолчанию (для тестов и экрана настроек). */
    void reset(UUID organizationId, String key);
}
