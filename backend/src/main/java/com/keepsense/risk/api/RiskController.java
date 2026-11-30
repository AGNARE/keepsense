package com.keepsense.risk.api;

import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskAlgorithm;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.risk.service.RiskRadarService;
import com.keepsense.risk.service.RiskService;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Риск: радар, карточка, пересчёт, симулятор, стоимость (раздел 8.5 ТЗ). */
@RestController
public class RiskController {

    private final RiskService riskService;
    private final RiskRadarService radarService;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final OrgFacade orgFacade;

    public RiskController(
            RiskService riskService,
            RiskRadarService radarService,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            OrgFacade orgFacade) {
        this.riskService = riskService;
        this.radarService = radarService;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.orgFacade = orgFacade;
    }

    public record SimulateRequest(UUID employeeId, Map<String, Double> features) {}

    public record RecalcResponse(UUID jobId) {}

    @GetMapping("/api/v1/risk")
    @PreAuthorize("hasAuthority('risk.read')")
    public RiskRadarService.RadarResponse radar(
            @RequestParam(name = "level", required = false) Set<RiskLevel> levels,
            @RequestParam(name = "departmentId", required = false) UUID departmentId,
            @RequestParam(name = "hasActiveAction", required = false) Boolean hasActiveAction,
            @RequestParam(name = "sort", required = false) String sort,
            @RequestParam(name = "page", required = false, defaultValue = "0") int page,
            @RequestParam(name = "size", required = false, defaultValue = "25") int size) {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RISK_READ);
        return radarService.radar(
                organizationId, visible, levels == null ? Set.of() : levels, departmentId, hasActiveAction, sort, page,
                Math.min(size, 100));
    }

    @GetMapping("/api/v1/risk/{employeeId}")
    @PreAuthorize("hasAuthority('risk.read')")
    public Map<String, Object> card(@PathVariable UUID employeeId) {
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.RISK_READ);
        UUID organizationId = currentUserProvider.requireOrganizationId();
        RiskFacade.RiskView latest = riskService
                .latest(organizationId, employeeId)
                .orElseThrow(() -> ApiException.notFound("Снимок риска ещё не рассчитан"));
        List<RiskFacade.RiskView> history = riskService.history(organizationId, employeeId, 30);
        return Map.of("snapshot", latest, "history", history);
    }

    @PostMapping("/api/v1/risk/recalculate")
    @PreAuthorize("hasAuthority('risk.recalculate')")
    public RecalcResponse recalculateAll() {
        UUID jobId = riskService.recalculateAll(
                currentUserProvider.requireOrganizationId(), currentUserProvider.requireUserId());
        return new RecalcResponse(jobId);
    }

    @PostMapping("/api/v1/risk/{employeeId}/recalculate")
    @PreAuthorize("hasAuthority('risk.recalculate')")
    public RiskFacade.RiskView recalculate(@PathVariable UUID employeeId) {
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.RISK_RECALCULATE);
        return riskService.recalculate(
                currentUserProvider.requireOrganizationId(), employeeId, RiskTrigger.MANUAL);
    }

    @GetMapping("/api/v1/risk/jobs/{jobId}")
    @PreAuthorize("hasAuthority('risk.recalculate')")
    public RiskFacade.RecalcJobView job(@PathVariable UUID jobId) {
        return riskService.job(currentUserProvider.requireOrganizationId(), jobId);
    }

    @PostMapping("/api/v1/risk/simulate")
    @PreAuthorize("hasAuthority('risk.read')")
    public RiskFacade.SimulateResult simulate(@RequestBody SimulateRequest request) {
        accessPolicy.assertCanAccessEmployee(request.employeeId(), Permission.RISK_READ);
        return riskService.simulate(
                currentUserProvider.requireOrganizationId(),
                request.employeeId(),
                request.features() == null ? Map.of() : request.features());
    }

    public record CostResponse(BigDecimal amount, String currency, String note) {}

    @GetMapping("/api/v1/risk/cost")
    @PreAuthorize("hasAuthority('salary.read')")
    public CostResponse cost() {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RISK_READ);
        BigDecimal amount = riskService.costUnderRisk(organizationId, visible);
        String currency = orgFacade.organization(organizationId).currency();
        return new CostResponse(amount, currency, "оценочно, на основе настроек");
    }

    @GetMapping("/api/v1/models")
    @PreAuthorize("hasAuthority('model.select')")
    public List<ModelCardDto> models() {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        RiskAlgorithm active = riskService.activeAlgorithm(organizationId);
        List<ModelCardDto> cards = new java.util.ArrayList<>();
        try {
            for (var card : riskService.modelCards()) {
                cards.add(new ModelCardDto(
                        card.algorithm(),
                        card.version(),
                        card.trainedAt(),
                        card.dataOrigin(),
                        card.calibrated(),
                        card.metrics(),
                        card.descriptionRu(),
                        card.algorithm().equals(active.name())));
            }
        } catch (RuntimeException e) {
            for (RiskAlgorithm algorithm : RiskAlgorithm.values()) {
                cards.add(new ModelCardDto(
                        algorithm.name(), null, null, null, false, Map.of(), algorithm.titleRu(),
                        algorithm == active));
            }
        }
        return cards;
    }

    public record ModelCardDto(
            String algorithm,
            String version,
            String trainedAt,
            String dataOrigin,
            boolean calibrated,
            Map<String, Double> metrics,
            String descriptionRu,
            boolean active) {}

    public record SelectModelRequest(RiskAlgorithm algorithm, boolean recalculate) {}

    @org.springframework.web.bind.annotation.PutMapping("/api/v1/models/active")
    @PreAuthorize("hasAuthority('model.select')")
    public void selectModel(@RequestBody SelectModelRequest request) {
        riskService.selectAlgorithm(
                currentUserProvider.requireOrganizationId(),
                request.algorithm(),
                currentUserProvider.requireUserId(),
                request.recalculate());
    }
}
