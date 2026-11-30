package com.keepsense.actions.service;

import com.keepsense.actions.domain.RewardCalculator;
import com.keepsense.actions.domain.RewardLevel;
import com.keepsense.org.OrgFacade;
import com.keepsense.reco.RecoFacade;
import com.keepsense.reco.domain.RecoSegment;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.error.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сумма премии (5.7, BR-ACT-4): сервер берёт оклад сотрудника, процент уровня из настроек организации и
 * множитель удержания для сегмента {@code RETAIN_PRIORITY}. Руководитель суммы не видит — он выбирает только
 * уровень.
 */
@Service
@Transactional(readOnly = true)
public class RewardService {

    /** Готовый расчёт: сумма, валюта, процент уровня, предел и признак применённого множителя. */
    public record Calculation(
            BigDecimal amount,
            String currency,
            BigDecimal percent,
            BigDecimal cap,
            boolean retentionMultiplier,
            String segment) {}

    private final OrgFacade orgFacade;
    private final SettingsFacade settingsFacade;

    public RewardService(OrgFacade orgFacade, SettingsFacade settingsFacade) {
        this.orgFacade = orgFacade;
        this.settingsFacade = settingsFacade;
    }

    public Calculation calculate(UUID organizationId, UUID employeeId, RewardLevel level, String riskLevel, Double kpi) {
        OrgFacade.EmployeeInfo employee = orgFacade
                .findEmployee(organizationId, employeeId)
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
        if (employee.salary() == null) {
            throw ApiException.validation(
                    "employeeId", "У сотрудника не задан оклад — сумма премии не может быть рассчитана");
        }
        SettingsFacade.RewardSettings rewards = settingsFacade.rewards(organizationId);
        String segment = segment(organizationId, riskLevel, kpi);
        boolean retentionPriority = RecoSegment.RETAIN_PRIORITY.name().equals(segment);
        BigDecimal amount = RewardCalculator.amount(employee.salary(), level, rewards, retentionPriority);
        return new Calculation(
                amount,
                orgFacade.organization(organizationId).currency(),
                RewardCalculator.percentFor(level, rewards),
                RewardCalculator.cap(employee.salary(), rewards),
                retentionPriority,
                segment);
    }

    /** Сегмент 5.7 по уровню риска и KPI — тот же расчёт, что в рекомендациях (FR-REC-1). */
    public String segment(UUID organizationId, String riskLevel, Double kpi) {
        SettingsFacade.RecoSettings reco = settingsFacade.reco(organizationId);
        return RecoFacade.segment(riskLevel == null ? "NONE" : riskLevel, kpi, reco.kpiHigh(), reco.kpiMid())
                .name();
    }
}