package com.keepsense.signals.api;

import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.signals.SignalsFacade;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Признаки и покрытие (FR-SIG-6, раздел 8.4).
 *
 * <p>Доступ: {@code risk.read} (MANAGER — команда, HR/OWNER — все) или собственный сотрудник.
 * Сотруднику отдаются только его признаки — без балла и уровня риска (BR-PRIV-1).
 */
@RestController
@RequestMapping("/api/v1")
public class SignalsController {

    private final SignalsFacade signalsFacade;
    private final AccessPolicy accessPolicy;

    public SignalsController(SignalsFacade signalsFacade, AccessPolicy accessPolicy) {
        this.signalsFacade = signalsFacade;
        this.accessPolicy = accessPolicy;
    }

    @GetMapping("/employees/{employeeId}/signals")
    public SignalsDto signals(@PathVariable UUID employeeId) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        boolean allowed = accessPolicy.canAccessEmployee(employeeId, Permission.RISK_READ)
                || user.employeeId().equals(employeeId);
        if (!allowed) {
            throw ApiException.accessDenied("Нет доступа к признакам этого сотрудника");
        }
        SignalsFacade.SignalSnapshotView view =
                signalsFacade.computeNow(user.organizationId(), employeeId);
        return new SignalsDto(
                view.employeeId(),
                view.computedAt(),
                view.features(),
                view.measured(),
                view.coverage(),
                SignalsFacade.FEATURE_SCHEMA_VERSION);
    }

    /** Сводка покрытия по области видимости вызывающего — для «Моей очереди». */
    @GetMapping("/signals/coverage")
    @PreAuthorize("hasAuthority('risk.read')")
    public CoverageDto coverage() {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RISK_READ);
        SignalsFacade.CoverageSummary summary = signalsFacade.coverage(user.organizationId(), visible);
        return new CoverageDto(
                summary.employees(),
                summary.withSnapshot(),
                summary.sufficient(),
                summary.insufficient(),
                summary.averageCoverage(),
                summary.minCoverage(),
                SignalsFacade.FEATURE_SCHEMA_VERSION);
    }
}
