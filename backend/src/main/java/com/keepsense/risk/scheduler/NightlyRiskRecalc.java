package com.keepsense.risk.scheduler;

import com.keepsense.org.OrgFacade;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.risk.service.RiskService;
import com.keepsense.shared.event.Events;
import java.util.List;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Ночной пересчёт риска (FR-RSK-2а): 02:00 по часовому поясу организации. */
@Component
public class NightlyRiskRecalc {

    private static final Logger log = LoggerFactory.getLogger(NightlyRiskRecalc.class);

    private final OrgFacade orgFacade;
    private final RiskService riskService;
    private final ApplicationEventPublisher events;

    public NightlyRiskRecalc(OrgFacade orgFacade, RiskService riskService, ApplicationEventPublisher events) {
        this.orgFacade = orgFacade;
        this.riskService = riskService;
        this.events = events;
    }

    @Scheduled(cron = "${keepsense.scheduler.nightly-cron:0 0 2 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "nightly-risk-recalc", lockAtMostFor = "PT2H", lockAtLeastFor = "PT1M")
    public void recalculateAll() {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return;
        }
        UUID organizationId = organization.id();
        List<UUID> employees = orgFacade.activeEmployeeIds(organizationId);
        log.info("Ночной пересчёт риска: {} сотрудников", employees.size());
        int processed = 0;
        for (UUID employeeId : employees) {
            try {
                riskService.recalculate(organizationId, employeeId, RiskTrigger.NIGHTLY);
                processed++;
            } catch (RuntimeException e) {
                log.warn("Ночной пересчёт не удался для {}: {}", employeeId, e.getMessage());
            }
        }
        events.publishEvent(new Events.RiskRecalculated(organizationId, new java.util.HashSet<>(employees)));
        log.info("Ночной пересчёт завершён: {} из {}", processed, employees.size());
    }
}
