package com.keepsense.notifications.api;

import com.keepsense.notifications.NotificationFacade;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Уведомления (раздел 8.7 ТЗ): список, отметить одно, отметить все.
 *
 * <p>Доступ — любой аутентифицированный пользователь, но только к своим записям: {@code user_id} берётся из сессии,
 * а не из запроса.
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private static final int PAGE_SIZE = 50;

    private final NotificationFacade notificationFacade;
    private final CurrentUserProvider currentUserProvider;

    public NotificationController(
            NotificationFacade notificationFacade, CurrentUserProvider currentUserProvider) {
        this.notificationFacade = notificationFacade;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public NotificationListDto list() {
        AuthPrincipal principal = currentUserProvider.require();
        List<NotificationDto> items = notificationFacade
                .latest(principal.organizationId(), principal.userId(), PAGE_SIZE)
                .stream()
                .map(view -> new NotificationDto(
                        view.id(),
                        view.type(),
                        view.title(),
                        view.body(),
                        view.link(),
                        view.createdAt(),
                        view.readAt(),
                        view.emailSent(),
                        view.unread()))
                .toList();
        return new NotificationListDto(
                items, notificationFacade.unreadCount(principal.organizationId(), principal.userId()));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@PathVariable UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        notificationFacade.markRead(principal.organizationId(), principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public Map<String, Integer> markAllRead() {
        AuthPrincipal principal = currentUserProvider.require();
        int updated = notificationFacade.markAllRead(principal.organizationId(), principal.userId());
        return Map.of("updated", updated);
    }
}
