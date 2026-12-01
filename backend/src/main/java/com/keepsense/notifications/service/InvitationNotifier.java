package com.keepsense.notifications.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.Role;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * {@code INVITATION_CREATED} (D-102): при создании приглашения HR получает уведомление со ссылкой активации —
 * она нужна, когда почта выключена и ссылку передают вручную.
 *
 * <p>Подписка на событие вместо прямого вызова: {@code identity} не зависит от {@code notifications}.
 */
@Component
public class InvitationNotifier {

    private final NotificationFacade notificationFacade;
    private final IdentityFacade identityFacade;

    public InvitationNotifier(NotificationFacade notificationFacade, IdentityFacade identityFacade) {
        this.notificationFacade = notificationFacade;
        this.identityFacade = identityFacade;
    }

    @EventListener
    public void onUserInvited(Events.UserInvited event) {
        String email = identityFacade
                .user(event.organizationId(), event.userId())
                .map(IdentityFacade.UserInfo::email)
                .orElse("");
        String body = "Приглашён пользователь " + email
                + (event.activationPath() == null || event.activationPath().isBlank()
                        ? ""
                        : ". Ссылка активации: " + event.activationPath());
        for (IdentityFacade.UserInfo hr :
                identityFacade.activeUsersByRole(event.organizationId(), Role.HR)) {
            notificationFacade.send(
                    event.organizationId(),
                    hr.userId(),
                    NotificationType.INVITATION_CREATED,
                    NotificationType.INVITATION_CREATED.defaultTitle(),
                    body,
                    NotificationType.INVITATION_CREATED.link());
        }
    }
}
