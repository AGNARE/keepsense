package com.keepsense.surveys.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.org.OrgFacade;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.repo.PulseResponseRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code PulseReminder} (ТЗ 6.4): ежедневно в 10:00 напоминает не ответившим на открытый раунд.
 * Повтор в тот же день гасится отметкой {@code pulse_round.last_reminder_at}.
 */
@Component
public class PulseReminder {

    private static final Logger log = LoggerFactory.getLogger(PulseReminder.class);

    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final PulseRoundService rounds;
    private final PulseResponseRepository responses;
    private final NotificationFacade notifications;

    public PulseReminder(
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            PulseRoundService rounds,
            PulseResponseRepository responses,
            NotificationFacade notifications) {
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.rounds = rounds;
        this.responses = responses;
        this.notifications = notifications;
    }

    @Scheduled(cron = "${keepsense.scheduler.pulse-reminder-cron:0 0 10 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "pulse-reminder", lockAtMostFor = "PT20M", lockAtLeastFor = "PT5M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /** @return сколько напоминаний отправлено */
    @Transactional
    public int run(Instant now) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return 0;
        }
        UUID organizationId = organization.id();
        ZoneId zone = ZoneId.of(organization.timezone());
        PulseRound round = rounds.openRound(organizationId, now).orElse(null);
        if (round == null) {
            return 0;
        }
        LocalDate today = LocalDate.ofInstant(now, zone);
        if (round.getLastReminderAt() != null
                && LocalDate.ofInstant(round.getLastReminderAt(), zone).equals(today)) {
            return 0;
        }
        int sent = 0;
        String link = NotificationType.PULSE_REMINDER.link(round.getId());
        for (IdentityFacade.UserInfo user : identityFacade.users(organizationId)) {
            if (user.status() != com.keepsense.identity.domain.UserStatus.ACTIVE || user.employeeId() == null) {
                continue;
            }
            boolean submitted = responses
                    .findByRoundIdAndEmployeeId(round.getId(), user.employeeId())
                    .map(response -> !response.isDraft())
                    .orElse(false);
            if (submitted) {
                continue;
            }            notifications.send(
                    organizationId,
                    user.userId(),
                    NotificationType.PULSE_REMINDER,
                    NotificationType.PULSE_REMINDER.defaultTitle(),
                    "Раунд закрывается " + LocalDate.ofInstant(round.getClosesAt(), zone) + ". Ответьте, пожалуйста.",
                    link);
            sent++;
        }
        if (sent > 0) {
            round.setLastReminderAt(now);
            log.info("Напоминание о пульсе отправлено {} пользователям", sent);
        }
        return sent;
    }
}
