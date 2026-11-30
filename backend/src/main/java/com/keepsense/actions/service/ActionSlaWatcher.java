package com.keepsense.actions.service;

import com.keepsense.actions.domain.ActionEventType;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ApprovalPolicy;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.repo.HrActionEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.ports.NotificationPort;
import com.keepsense.shared.security.Role;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Напоминания по SLA (FR-ACT-9):
 * <ul>
 *   <li>{@code PROPOSED} без решения дольше {@code sla-reminder-hours} (48 ч) — напоминание утверждающему;</li>
 *   <li>{@code PROPOSED} дольше {@code sla-escalation-business-days} (5 рабочих дней) — уведомление владельцу;</li>
 *   <li>{@code APPROVED} с просроченным сроком — ответственному и HR.</li>
 * </ul>
 *
 * <p>Повторные уведомления одного типа по одному действию гасятся на 24 часа через журнал {@code hr_action_event}.
 */
@Component
public class ActionSlaWatcher {

    private static final Logger log = LoggerFactory.getLogger(ActionSlaWatcher.class);
    private static final Duration DEDUPE_WINDOW = Duration.ofHours(24);

    private final OrgFacade orgFacade;
    private final HrActionRepository actions;
    private final HrActionEventRepository events;
    private final ActionEventWriter eventWriter;
    private final ApprovalService approvalService;
    private final IdentityFacade identityFacade;
    private final SettingsFacade settingsFacade;
    private final ObjectProvider<NotificationPort> notifications;

    public ActionSlaWatcher(
            OrgFacade orgFacade,
            HrActionRepository actions,
            HrActionEventRepository events,
            ActionEventWriter eventWriter,
            ApprovalService approvalService,
            IdentityFacade identityFacade,
            SettingsFacade settingsFacade,
            ObjectProvider<NotificationPort> notifications) {
        this.orgFacade = orgFacade;
        this.actions = actions;
        this.events = events;
        this.eventWriter = eventWriter;
        this.approvalService = approvalService;
        this.identityFacade = identityFacade;
        this.settingsFacade = settingsFacade;
        this.notifications = notifications;
    }

    @Scheduled(cron = "${keepsense.scheduler.action-sla-cron:0 5 * * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "action-sla-watcher", lockAtMostFor = "PT20M", lockAtLeastFor = "PT1M")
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
        SettingsFacade.ActionSettings settings = settingsFacade.actions(organizationId);
        int sent = 0;

        for (HrAction action : actions.findByOrganizationIdAndStatus(organizationId, ActionStatus.PROPOSED)) {
            Duration age = Duration.between(action.getCreatedAt(), now);
            if (age.toHours() >= settings.slaReminderHours()
                    && !recently(action, ActionEventType.SLA_REMINDER, now)) {
                ApprovalPolicy.Route route = approvalService.routeFor(organizationId, action);
                Optional<UUID> approver =
                        approvalService.approverUserId(organizationId, route, action.getProposedBy());
                approver.ifPresent(userId -> notifyUser(
                        organizationId,
                        userId,
                        "ACTION_SLA_REMINDER",
                        "Напоминание: действие ждёт согласования",
                        action.getTitle() + " — без решения уже " + age.toHours() + " ч",
                        "/actions/" + action.getId()));
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("ageHours", age.toHours());
                payload.put("rule", route.rule());
                eventWriter.write(
                        action,
                        ActionEventType.SLA_REMINDER,
                        null,
                        action.getStatus(),
                        action.getStatus(),
                        payload,
                        now);
                sent++;
            }

            LocalDate createdDate = LocalDate.ofInstant(action.getCreatedAt(), zone);
            int businessDays = businessDaysBetween(organizationId, createdDate, today);
            if (businessDays >= settings.slaEscalationBusinessDays()
                    && !recently(action, ActionEventType.SLA_ESCALATION, now)) {
                for (IdentityFacade.UserInfo owner :
                        identityFacade.activeUsersByRole(organizationId, Role.OWNER)) {
                    notifyUser(
                            organizationId,
                            owner.userId(),
                            "ACTION_SLA_ESCALATION",
                            "Действие не согласовано более "
                                    + settings.slaEscalationBusinessDays() + " рабочих дней",
                            action.getTitle(),
                            "/actions/" + action.getId());
                }
                eventWriter.write(
                        action,
                        ActionEventType.SLA_ESCALATION,
                        null,
                        action.getStatus(),
                        action.getStatus(),
                        Map.of("businessDays", businessDays),
                        now);
                sent++;
            }
        }

        for (HrAction action : actions.findByOrganizationIdAndStatus(organizationId, ActionStatus.APPROVED)) {
            if (action.getDueDate() == null
                    || !action.getDueDate().isBefore(today)
                    || recently(action, ActionEventType.SLA_OVERDUE, now)) {
                continue;
            }
            if (action.getResponsibleId() != null) {
                identityFacade
                        .userByEmployee(organizationId, action.getResponsibleId())
                        .ifPresent(user -> notifyUser(
                                organizationId,
                                user.userId(),
                                "ACTION_OVERDUE",
                                "Просрочен срок действия",
                                action.getTitle() + " — срок был " + action.getDueDate(),
                                "/actions/" + action.getId()));
            }
            for (IdentityFacade.UserInfo hr : identityFacade.activeUsersByRole(organizationId, Role.HR)) {
                notifyUser(
                        organizationId,
                        hr.userId(),
                        "ACTION_OVERDUE",
                        "Просрочен срок действия",
                        action.getTitle() + " — срок был " + action.getDueDate(),
                        "/actions/" + action.getId());
            }
            eventWriter.write(
                    action,
                    ActionEventType.SLA_OVERDUE,
                    null,
                    action.getStatus(),
                    action.getStatus(),
                    Map.of("dueDate", action.getDueDate().toString()),
                    now);
            sent++;
        }
        if (sent > 0) {
            log.info("SLA-наблюдатель отправил {} уведомлений", sent);
        }
        return sent;
    }

    private boolean recently(HrAction action, ActionEventType type, Instant now) {
        return events.existsByActionIdAndTypeAndAtAfter(action.getId(), type, now.minus(DEDUPE_WINDOW));
    }

    private int businessDaysBetween(UUID organizationId, LocalDate from, LocalDate to) {
        int count = 0;
        LocalDate cursor = from.plusDays(1);
        while (!cursor.isAfter(to)) {
            if (orgFacade.isWorkingDay(organizationId, cursor)) {
                count++;
            }
            cursor = cursor.plusDays(1);
        }
        return count;
    }

    private void notifyUser(
            UUID organizationId, UUID userId, String type, String title, String body, String link) {
        NotificationPort port = notifications.getIfAvailable();
        if (port == null || userId == null) {
            return;
        }
        try {
            port.notify(organizationId, userId, type, title, body, link);
        } catch (RuntimeException failure) {
            log.warn("Уведомление {} не отправлено {}: {}", type, userId, failure.getMessage());
        }
    }

    /** Список типов, которые наблюдатель отправляет: используется тестами и документацией. */
    public List<String> notificationTypes() {
        return List.of("ACTION_SLA_REMINDER", "ACTION_SLA_ESCALATION", "ACTION_OVERDUE");
    }
}