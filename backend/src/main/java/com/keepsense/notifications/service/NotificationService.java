package com.keepsense.notifications.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.notifications.domain.Notification;
import com.keepsense.notifications.repo.NotificationRepository;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.ports.NotificationPort;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Единственная реализация канала уведомлений: пишет in-app запись и, если канал включён, отправляет письмо.
 *
 * <p>Одновременно реализует строковый {@link NotificationPort} (решение D-214): модули M4 продолжают работать без
 * изменений, а типы из D-102 приходят как {@link NotificationType}.
 */
@Service
@Transactional
public class NotificationService implements NotificationFacade, NotificationPort {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final int MAX_TITLE = 300;
    private static final int MAX_BODY = 2000;
    private static final int MAX_LINK = 500;

    private final NotificationRepository notifications;
    private final IdentityFacade identityFacade;
    private final MailGateway mail;

    public NotificationService(
            NotificationRepository notifications, IdentityFacade identityFacade, MailGateway mail) {
        this.notifications = notifications;
        this.identityFacade = identityFacade;
        this.mail = mail;
    }

    @Override
    public UUID send(
            UUID organizationId,
            UUID userId,
            NotificationType type,
            String title,
            String body,
            String link) {
        if (organizationId == null || userId == null) {
            log.warn("Уведомление {} не отправлено: не указан пользователь", type);
            return null;
        }
        String resolvedTitle = truncate(title == null || title.isBlank() ? type.defaultTitle() : title, MAX_TITLE);
        String resolvedBody = truncate(body, MAX_BODY);
        String resolvedLink = truncate(link, MAX_LINK);

        boolean emailSent = false;
        if (mail.enabled()) {
            String email = identityFacade
                    .user(organizationId, userId)
                    .map(IdentityFacade.UserInfo::email)
                    .orElse(null);
            String text = resolvedBody == null ? resolvedTitle : resolvedTitle + "\n\n" + resolvedBody;
            if (resolvedLink != null) {
                text = text + "\n\n" + resolvedLink;
            }
            emailSent = mail.send(email, resolvedTitle, text);
        }

        Notification notification = new Notification();
        notification.setOrganizationId(organizationId);
        notification.setUserId(userId);
        notification.setType(type.name());
        notification.setTitle(resolvedTitle);
        notification.setBody(resolvedBody);
        notification.setLink(resolvedLink);
        notification.setEmailSent(emailSent);
        notifications.save(notification);
        return notification.getId();
    }

    /**
     * Строковый порт (D-214). Неизвестное имя типа не теряется: запись создаётся, но в лог уходит предупреждение,
     * чтобы расхождение с D-102 было видно.
     */
    @Override
    public void notify(
            UUID organizationId, UUID userId, String type, String title, String body, String link) {
        NotificationType resolved = NotificationType.parse(type);
        if (resolved == null) {
            log.warn("Неизвестный тип уведомления «{}»: проверьте D-102", type);
            sendRaw(organizationId, userId, type, title, body, link);
            return;
        }
        send(organizationId, userId, resolved, title, body, link);
    }

    private void sendRaw(
            UUID organizationId, UUID userId, String type, String title, String body, String link) {
        if (organizationId == null || userId == null) {
            return;
        }
        Notification notification = new Notification();
        notification.setOrganizationId(organizationId);
        notification.setUserId(userId);
        notification.setType(truncate(type, 50));
        notification.setTitle(truncate(title, MAX_TITLE));
        notification.setBody(truncate(body, MAX_BODY));
        notification.setLink(truncate(link, MAX_LINK));
        notifications.save(notification);
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationView> latest(UUID organizationId, UUID userId, int limit) {
        int size = limit <= 0 ? 50 : Math.min(limit, 50);
        return notifications
                .findByOrganizationIdAndUserIdOrderByCreatedAtDesc(
                        organizationId, userId, PageRequest.of(0, size))
                .stream()
                .map(NotificationService::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(UUID organizationId, UUID userId) {
        return notifications.countByOrganizationIdAndUserIdAndReadAtIsNull(organizationId, userId);
    }

    @Override
    public void markRead(UUID organizationId, UUID userId, UUID notificationId) {
        Notification notification = notifications
                .findByIdAndOrganizationIdAndUserId(notificationId, organizationId, userId)
                .orElseThrow(() -> ApiException.notFound("Уведомление не найдено"));
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
            notifications.save(notification);
        }
    }

    @Override
    public int markAllRead(UUID organizationId, UUID userId) {
        return notifications.markAllRead(organizationId, userId, Instant.now());
    }

    @Override
    public UUID importFinished(UUID organizationId, UUID userId, UUID jobId, String summary) {
        return send(
                organizationId,
                userId,
                NotificationType.IMPORT_FINISHED,
                NotificationType.IMPORT_FINISHED.defaultTitle(),
                summary,
                NotificationType.IMPORT_FINISHED.link(jobId));
    }

    private static NotificationView toView(Notification notification) {
        return new NotificationView(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getBody(),
                notification.getLink(),
                notification.getCreatedAt(),
                notification.getReadAt(),
                notification.isEmailSent());
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
