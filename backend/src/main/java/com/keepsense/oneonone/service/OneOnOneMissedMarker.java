package com.keepsense.oneonone.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.event.Events;
import java.time.Duration;
import java.time.Instant;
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
 * {@code OneOnOneMissedMarker} (ТЗ 6.4, FR-1ON1-3): ежедневно в 04:00 ставит {@code MISSED}, если встреча всё ещё
 * {@code PLANNED}, прошло 7 дней и организатор получил оба напоминания (в день встречи и через 3 дня).
 *
 * <p>Отметка снимается «Состоялась» в течение 14 дней — тогда {@link OneOnOneService#complete} ставит
 * {@code COMPLETED} и {@code late_confirmed = true}.
 */
@Component
public class OneOnOneMissedMarker {

    private static final Logger log = LoggerFactory.getLogger(OneOnOneMissedMarker.class);
    static final Duration MISSED_AFTER = Duration.ofDays(7);

    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final OneOnOneRepository meetings;
    private final NotificationFacade notifications;
    private final ApplicationEventPublisher publisher;

    public OneOnOneMissedMarker(
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            OneOnOneRepository meetings,
            NotificationFacade notifications,
            ApplicationEventPublisher publisher) {
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.meetings = meetings;
        this.notifications = notifications;
        this.publisher = publisher;
    }

    @Scheduled(cron = "${keepsense.scheduler.oneonone-missed-cron:0 0 4 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "oneonone-missed-marker", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /** @return сколько встреч помечено пропущенными */
    @Transactional
    public int run(Instant now) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return 0;
        }
        UUID organizationId = organization.id();
        Instant threshold = now.minus(MISSED_AFTER);
        List<OneOnOne> overdue = meetings.findByOrganizationIdAndStatusAndScheduledAtBefore(
                organizationId, OneOnOneStatus.PLANNED, threshold);
        int marked = 0;
        for (OneOnOne meeting : overdue) {
            // Правило 7 дней проверяется и здесь, а не только в запросе: сервис не должен зависеть от того,
            // насколько точно репозиторий повторил условие FR-1ON1-3.
            if (!meeting.getScheduledAt().isBefore(threshold)) {
                continue;
            }
            if (meeting.getReminderDaySentAt() == null || meeting.getReminderPlus3SentAt() == null) {
                continue;
            }
            meeting.setStatus(OneOnOneStatus.MISSED);
            meetings.save(meeting);
            identityFacade
                    .userByEmployee(organizationId, meeting.getOrganizerId())
                    .ifPresent(user -> notifications.send(
                            organizationId,
                            user.userId(),
                            NotificationType.ONE_ON_ONE_MISSED,
                            NotificationType.ONE_ON_ONE_MISSED.defaultTitle(),
                            "Встреча от " + meeting.getScheduledAt() + " не состоялась. Отметьте «Состоялась», если она прошла.",
                            NotificationType.ONE_ON_ONE_MISSED.link(meeting.getId())));
            publisher.publishEvent(new Events.OneOnOneChanged(
                    organizationId, Set.of(meeting.getEmployeeId(), meeting.getOrganizerId())));
            marked++;
        }
        if (marked > 0) {
            log.info("Помечено пропущенными встреч 1:1: {}", marked);
        }
        return marked;
    }
}
