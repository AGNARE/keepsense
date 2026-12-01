package com.keepsense.notifications.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.notifications.repo.NotificationRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.signals.SignalsFacade;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code RATING_REQUIRED} (ТЗ 6.4, D-102): с 1-го по 5-е число руководитель получает уведомление, если за прошлый
 * месяц не выставлены оценки кому-то из его команды. Повтор в тот же месяц гасится проверкой журнала уведомлений.
 */
@Component
public class RatingReminder {

    private static final Logger log = LoggerFactory.getLogger(RatingReminder.class);
    private static final int LAST_DAY = 5;

    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final SignalsFacade signalsFacade;
    private final NotificationFacade notificationFacade;
    private final NotificationRepository notifications;

    public RatingReminder(
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            SignalsFacade signalsFacade,
            NotificationFacade notificationFacade,
            NotificationRepository notifications) {
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.signalsFacade = signalsFacade;
        this.notificationFacade = notificationFacade;
        this.notifications = notifications;
    }

    @Scheduled(cron = "${keepsense.scheduler.rating-reminder-cron:0 10 3 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "rating-reminder", lockAtMostFor = "PT20M", lockAtLeastFor = "PT5M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /** @return сколько уведомлений отправлено */
    @Transactional
    public int run(Instant now) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return 0;
        }
        UUID organizationId = organization.id();
        ZoneId zone = ZoneId.of(organization.timezone());
        LocalDate today = LocalDate.ofInstant(now, zone);
        if (today.getDayOfMonth() > LAST_DAY) {
            return 0;
        }
        YearMonth period = YearMonth.from(today).minusMonths(1);
        Instant monthStart = ZonedDateTime.of(
                        today.withDayOfMonth(1).atStartOfDay(), zone)
                .toInstant();
        int sent = 0;
        for (OrgFacade.EmployeeInfo employee : orgFacade.activeEmployees(organizationId)) {
            if (!orgFacade.hasSubordinates(organizationId, employee.id())) {
                continue;
            }
            List<UUID> missing = signalsFacade.employeesNeedingRating(organizationId, employee.id(), period);
            if (missing.isEmpty()) {
                continue;
            }
            IdentityFacade.UserInfo user = identityFacade
                    .userByEmployee(organizationId, employee.id())
                    .orElse(null);
            if (user == null) {
                continue;
            }
            if (notifications.existsByOrganizationIdAndUserIdAndTypeAndCreatedAtAfter(
                    organizationId, user.userId(), NotificationType.RATING_REQUIRED.name(), monthStart)) {
                continue;
            }
            notificationFacade.send(
                    organizationId,
                    user.userId(),
                    NotificationType.RATING_REQUIRED,
                    NotificationType.RATING_REQUIRED.defaultTitle(),
                    "За " + period + " не оценены сотрудники: " + missing.size()
                            + ". Оценка нужна до " + LAST_DAY + "-го числа.",
                    NotificationType.RATING_REQUIRED.link(period));
            sent++;
        }
        if (sent > 0) {
            log.info("Напоминание об оценке отправлено {} руководителям", sent);
        }
        return sent;
    }
}
