package com.keepsense.notifications;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Реестр типов уведомлений и их производителей (FR-NTF-2).
 *
 * <p>Реестр — вторая запись той же информации, что и {@link NotificationType}: тест сверяет его с enum и с
 * константами производителей. Если тип объявлен, но никто его не отправляет, тест падает — именно этого требовало
 * ТЗ («часть типов была объявлена, но не отправлялась»).
 */
public final class NotificationCatalog {

    /** Производитель: модуль и класс, который реально вызывает отправку. */
    public record Entry(NotificationType type, String producer, String note) {}

    private static final Map<NotificationType, Entry> ENTRIES;

    static {
        Map<NotificationType, Entry> entries = new EnumMap<>(NotificationType.class);
        entries.put(
                NotificationType.ACTION_TO_APPROVE,
                new Entry(
                        NotificationType.ACTION_TO_APPROVE,
                        "com.keepsense.actions.service.ActionService",
                        "создание предложения и напоминание по SLA (FR-ACT-9)"));
        entries.put(
                NotificationType.ACTION_APPROVED,
                new Entry(
                        NotificationType.ACTION_APPROVED, "com.keepsense.actions.service.ActionService", "решение HR/владельца"));
        entries.put(
                NotificationType.ACTION_REJECTED,
                new Entry(
                        NotificationType.ACTION_REJECTED, "com.keepsense.actions.service.ActionService", "решение HR/владельца"));
        entries.put(
                NotificationType.ACTION_OVERDUE,
                new Entry(
                        NotificationType.ACTION_OVERDUE,
                        "com.keepsense.actions.service.ActionSlaWatcher",
                        "ежедневный наблюдатель SLA"));
        entries.put(
                NotificationType.ACTION_SLA_ESCALATION,
                new Entry(
                        NotificationType.ACTION_SLA_ESCALATION,
                        "com.keepsense.actions.service.ActionSlaWatcher",
                        "эскалация владельцу"));
        entries.put(
                NotificationType.ACTION_DONE,
                new Entry(NotificationType.ACTION_DONE, "com.keepsense.actions.service.ActionService", "исполнение действия"));
        entries.put(
                NotificationType.PULSE_ROUND_OPENED,
                new Entry(NotificationType.PULSE_ROUND_OPENED, "com.keepsense.surveys.service.PulseScheduler", "создан раунд"));
        entries.put(
                NotificationType.PULSE_REMINDER,
                new Entry(NotificationType.PULSE_REMINDER, "com.keepsense.surveys.service.PulseReminder", "10:00, не ответившим"));
        entries.put(
                NotificationType.ONE_ON_ONE_SCHEDULED,
                new Entry(
                        NotificationType.ONE_ON_ONE_SCHEDULED,
                        "com.keepsense.oneonone.service.OneOnOneService",
                        "назначение встречи"));
        entries.put(
                NotificationType.ONE_ON_ONE_REMINDER,
                new Entry(
                        NotificationType.ONE_ON_ONE_REMINDER,
                        "com.keepsense.oneonone.service.OneOnOneReminder",
                        "09:00, в день встречи и через 3 дня"));
        entries.put(
                NotificationType.ONE_ON_ONE_MISSED,
                new Entry(
                        NotificationType.ONE_ON_ONE_MISSED,
                        "com.keepsense.oneonone.service.OneOnOneMissedMarker",
                        "04:00, автопометка MISSED"));
        entries.put(
                NotificationType.RATING_REQUIRED,
                new Entry(
                        NotificationType.RATING_REQUIRED,
                        "com.keepsense.notifications.service.RatingReminder",
                        "1–5 число месяца, руководителям"));
        entries.put(
                NotificationType.IMPORT_FINISHED,
                new Entry(
                        NotificationType.IMPORT_FINISHED,
                        "com.keepsense.notifications.NotificationFacade#importFinished",
                        "вызывающий код импорта появится в M6; путь отправки реализован и покрыт тестом"));
        entries.put(
                NotificationType.BUDGET_EXCEEDED,
                new Entry(
                        NotificationType.BUDGET_EXCEEDED,
                        "com.keepsense.actions.service.ActionService",
                        "владелец утвердил премию сверх бюджета (FR-ACT-6)"));
        entries.put(
                NotificationType.INVITATION_CREATED,
                new Entry(
                        NotificationType.INVITATION_CREATED,
                        "com.keepsense.notifications.service.InvitationNotifier",
                        "подписчик на Events.UserInvited"));
        if (!entries.keySet().equals(EnumSet.allOf(NotificationType.class))) {
            Set<NotificationType> missing = EnumSet.allOf(NotificationType.class);
            missing.removeAll(entries.keySet());
            throw new IllegalStateException("Не все типы уведомлений описаны в реестре: " + missing);
        }
        ENTRIES = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    private NotificationCatalog() {}

    public static Map<NotificationType, Entry> entries() {
        return ENTRIES;
    }

    public static Set<NotificationType> types() {
        return ENTRIES.keySet();
    }

    public static Entry entry(NotificationType type) {
        return ENTRIES.get(type);
    }
}
