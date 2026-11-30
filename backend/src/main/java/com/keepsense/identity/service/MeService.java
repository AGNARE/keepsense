package com.keepsense.identity.service;

import com.keepsense.identity.api.MeResponse;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.config.AppProperties;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.Role;
import com.keepsense.shared.web.QueueCountsPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сборка ответа {@code /me}: профиль, организация, permissions+scope, флаги, счётчики очереди. */
@Service
@Transactional(readOnly = true)
public class MeService {

    private final OrgFacade orgFacade;
    private final AppProperties properties;
    private final ObjectProvider<QueueCountsPort> queueCountsPort;

    public MeService(OrgFacade orgFacade, AppProperties properties, ObjectProvider<QueueCountsPort> queueCountsPort) {
        this.orgFacade = orgFacade;
        this.properties = properties;
        this.queueCountsPort = queueCountsPort;
    }

    public MeResponse build(AuthPrincipal principal) {
        OrgFacade.OrgInfo organization = orgFacade.organization(principal.organizationId());
        List<MeResponse.PermissionView> permissions = principal.role().permissions().entrySet().stream()
                .map(entry -> new MeResponse.PermissionView(entry.getKey().code(), entry.getValue().name()))
                .toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        QueueCountsPort port = queueCountsPort.getIfAvailable();
        if (port != null) {
            counts.putAll(port.counts(
                    principal.organizationId(), principal.userId(), principal.employeeId(), principal.role()));
        }
        return new MeResponse(
                new MeResponse.UserView(
                        principal.userId(),
                        principal.fullName(),
                        principal.role().name(),
                        principal.employeeId(),
                        principal.email()),
                new MeResponse.OrganizationView(organization.name(), organization.currency(), organization.timezone()),
                permissions,
                new MeResponse.FeaturesView(properties.getDemo().isEnabled(), properties.getMail().isEnabled()),
                counts);
    }

    public boolean canSeeSalary(AuthPrincipal principal) {
        return principal.role().has(Permission.SALARY_READ);
    }

    public Role role(AuthPrincipal principal) {
        return principal.role();
    }
}
