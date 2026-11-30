package com.keepsense.settings.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.security.CurrentUserProvider;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** Настройки организации (FR-SET-1, FR-SET-2): типизированный реестр ключей с валидацией и аудитом. */
@RestController
@PreAuthorize("hasAuthority('org.settings.manage')")
public class SettingsController {

    private final SettingsFacade settingsFacade;
    private final CurrentUserProvider currentUserProvider;

    public SettingsController(SettingsFacade settingsFacade, CurrentUserProvider currentUserProvider) {
        this.settingsFacade = settingsFacade;
        this.currentUserProvider = currentUserProvider;
    }

    public record SettingsView(
            Map<String, JsonNode> values,
            RiskView risk,
            KpiView kpi,
            RecoView reco,
            RewardsView rewards,
            ActionsView actions,
            SurveysView surveys) {}

    public record RiskView(int lowThreshold, int highThreshold, int minCoverage, String algorithm) {}

    public record KpiView(double weightTime, double weightReopen, double weightRating) {}

    public record RecoView(int kpiHigh, int kpiMid) {}

    public record RewardsView(
            java.math.BigDecimal levelSPct,
            java.math.BigDecimal levelMPct,
            java.math.BigDecimal levelLPct,
            java.math.BigDecimal maxBonusPct,
            java.math.BigDecimal retentionMultiplier,
            java.math.BigDecimal hrApprovalLimit) {}

    public record ActionsView(int slaReminderHours, int slaEscalationBusinessDays) {}

    public record SurveysView(int minGroupSize) {}

    public record UpdateRequest(JsonNode value) {}

    @GetMapping("/api/v1/settings")
    public SettingsView get() {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        var risk = settingsFacade.risk(organizationId);
        var kpi = settingsFacade.kpi(organizationId);
        var reco = settingsFacade.reco(organizationId);
        var rewards = settingsFacade.rewards(organizationId);
        var actions = settingsFacade.actions(organizationId);
        var surveys = settingsFacade.surveys(organizationId);
        return new SettingsView(
                settingsFacade.all(organizationId),
                new RiskView(risk.lowThreshold(), risk.highThreshold(), risk.minCoverage(), risk.algorithm()),
                new KpiView(kpi.weightTime(), kpi.weightReopen(), kpi.weightRating()),
                new RecoView(reco.kpiHigh(), reco.kpiMid()),
                new RewardsView(
                        rewards.levelSPct(),
                        rewards.levelMPct(),
                        rewards.levelLPct(),
                        rewards.maxBonusPct(),
                        rewards.retentionMultiplier(),
                        rewards.hrApprovalLimit()),
                new ActionsView(actions.slaReminderHours(), actions.slaEscalationBusinessDays()),
                new SurveysView(surveys.minGroupSize()));
    }

    @PutMapping("/api/v1/settings/{key}")
    public SettingsView update(@PathVariable String key, @RequestBody UpdateRequest request) {
        settingsFacade.update(
                currentUserProvider.requireOrganizationId(),
                key,
                request.value(),
                currentUserProvider.requireUserId());
        return get();
    }
}
