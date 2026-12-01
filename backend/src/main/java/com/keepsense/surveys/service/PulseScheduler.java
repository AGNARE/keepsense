package com.keepsense.surveys.service;

import com.keepsense.org.OrgFacade;
import java.time.Instant;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code PulseScheduler} (ТЗ 6.4): ежечасно проверяет расписание и открывает раунд, рассылая
 * {@code PULSE_ROUND_OPENED}.
 */
@Component
public class PulseScheduler {

    private final OrgFacade orgFacade;
    private final PulseRoundService rounds;

    public PulseScheduler(OrgFacade orgFacade, PulseRoundService rounds) {
        this.orgFacade = orgFacade;
        this.rounds = rounds;
    }

    @Scheduled(cron = "${keepsense.scheduler.pulse-cron:0 0 * * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "pulse-scheduler", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /** @return идентификатор созданного раунда или {@code null}, если открывать нечего */
    @Transactional
    public UUID run(Instant now) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return null;
        }
        return rounds.ensureRound(organization.id(), now).map(round -> round.getId()).orElse(null);
    }
}
