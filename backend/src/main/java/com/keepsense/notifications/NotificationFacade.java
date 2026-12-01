package com.keepsense.notifications;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code notifications} (правило 2 раздела 6.3).
 *
 * <p>Типизированный вход для своих модулей; {@link com.keepsense.shared.ports.NotificationPort} остаётся
 * строковым портом для тех, кто не должен зависеть от перечисления (FR-NTF-2, D-102).
 */
public interface NotificationFacade {

    record NotificationView(
            UUID id,
            String type,
            String title,
            String body,
            String link,
            Instant createdAt,
            Instant readAt,
            boolean emailSent) {

        public boolean unread() {
            return readAt == null;
        }
    }

    /** Отправить уведомление: in-app всегда, e-mail — если включён канал (FR-NTF-1). */
    UUID send(UUID organizationId, UUID userId, NotificationType type, String title, String body, String link);

    /** Последние уведомления пользователя (непрочитанные и прочитанные), новые сверху. */
    List<NotificationView> latest(UUID organizationId, UUID userId, int limit);

    long unreadCount(UUID organizationId, UUID userId);

    /** Отметить одно уведомление прочитанным; чужое — 404. */
    void markRead(UUID organizationId, UUID userId, UUID notificationId);

    /** Отметить все прочитанными; возвращает число изменённых. */
    int markAllRead(UUID organizationId, UUID userId);

    /**
     * {@code IMPORT_FINISHED} (D-102): вызывающий код импорта появится в M6, путь отправки готов и покрыт тестом.
     */
    UUID importFinished(UUID organizationId, UUID userId, UUID jobId, String summary);
}
