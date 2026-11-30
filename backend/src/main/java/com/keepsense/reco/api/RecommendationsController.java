package com.keepsense.reco.api;

import com.keepsense.reco.RecoFacade;
import com.keepsense.reco.domain.RecoSegment;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Рекомендации: список и рекомендация сотрудника (FR-REC-2). Сотруднику недоступны. */
@RestController
@PreAuthorize("hasAuthority('reco.read')")
public class RecommendationsController {

    private final RecoFacade recoFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;

    public RecommendationsController(
            RecoFacade recoFacade, AccessPolicy accessPolicy, CurrentUserProvider currentUserProvider) {
        this.recoFacade = recoFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/api/v1/recommendations")
    public List<RecoFacade.RecoView> list(@RequestParam(name = "segment", required = false) RecoSegment segment) {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RECO_READ);
        return recoFacade.list(organizationId, visible, segment);
    }

    @GetMapping("/api/v1/employees/{employeeId}/recommendation")
    public RecoFacade.RecoView byEmployee(@PathVariable UUID employeeId) {
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.RECO_READ);
        UUID organizationId = currentUserProvider.requireOrganizationId();
        return recoFacade
                .current(organizationId, employeeId)
                .orElseGet(() -> recoFacade.refresh(organizationId, employeeId));
    }
}
