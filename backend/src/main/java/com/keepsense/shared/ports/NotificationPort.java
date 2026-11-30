package com.keepsense.shared.ports;

import java.util.UUID;

/**
 * Порт уведомлений (FR-NTF-2, раздел 12.1). Реализуется модулем {@code notifications} на этапе M5; до его появления
 * модули берут бин через {@code ObjectProvider} и просто не отправляют уведомлений, не падая.
 *
 * <p>Ссылка ({@code link}) — постоянный путь сущности в интерфейсе (UX-6), например {@code /actions/{id}}.
 */
public interface NotificationPort {

    void notify(UUID organizationId, UUID userId, String type, String title, String body, String link);
}