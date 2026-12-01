package com.keepsense.oneonone.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.event.Events;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code OneOnOneReminder} (ТЗ 6.4, FR-1ON1-3): ежедневно в 09:00 напоминает организатору — в день встречи и
 * через 3 дня. Оба напоминания — обязательное условие автопометки {@code MISSED}.
 */
@Component
public class OneOnOneReminder {

    private static final Logger log = LoggerFactory.getLogger(OneOnOneReminder.class);

    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final OneOnOneRepository meetings;
    private final NotificationFacade notifications;

    public OneOnOneReminder(
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            OneOnOneRepository meetings,
            NotificationFacade notifications) {
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.meetings = meetings;
        this.notifications = notifications;
    }

    @Scheduled(cron = "${keepsense.scheduler.oneonone-reminder-cron:0 0 9 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "oneonone-reminder", lockAtMostFor = "PT20M", lockAtLeastFor = "PT5M")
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
        LocalDate today = LocalDate.ofInstant(now, zone);
        int sent = 0;
        List<OneOnOne> candidates = meetings.findByOrganizationIdAndStatusAndScheduledAtBetween(
                organizationId, OneOnOneStatus.PLANNED, now.minusSeconds(4L * 24 * 3600), now.plusSeconds(24 * 3600));
        for (OneOnOne meeting : candidates) {
            LocalDate meetingDate = LocalDate.ofInstant(meeting.getScheduledAt(), zone);
            boolean dayDue = meetingDate.equals(today) && meeting.getReminderDaySentAt() == null;
            boolean plus3Due = !meetingDate.plusDays(3).isAfter(today) && meeting.getReminderPlus3SentAt() == null;
            if (!dayDue && !plus3Due) {
                continue;
            }
            String title = dayDue
                    ? "Сегодня встреча 1:1"
                    : "Встреча 1:1 не состоялась — назначьте заново";
            identityFacade
                    .userByEmployee(organizationId, meeting.getOrganizerId())
                    .ifPresent(user -> notifications.send(
                            organizationId,
                            user.userId(),
                            NotificationType.ONE_ON_ONE_REMINDER,
                            NotificationType.ONE_ON_ONE_REMINDER.defaultTitle(),
                            title + (meeting.getTopic() == null ? "" : ": " + meeting.getTopic()),
                            NotificationType.ONE_ON_ONE_REMINDER.link(meeting.getId())));
            if (dayDue) {
                meeting.setReminderDaySentAt(now);
            }
            if (plus3Due) {
                meeting.setReminderPlus3SentAt(now);
            }
            meetings.save(meeting);
            sent++;
        }
        if (sent > 0) {
            log.info("Напоминания о встречах 1:1 отправлены: {}", sent);
        }
        return sent;
    }
}
