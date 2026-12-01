package com.keepsense.notifications.api;

import java.time.Instant;
import java.util.UUID;

/** Уведомление для колокольчика (FR-NTF-3). {@code emailSent} — честный факт доставки письма. */
public record NotificationDto(
        UUID id,
        String type,
        String title,
        String body,
        String link,
        Instant createdAt,
        Instant readAt,
        boolean emailSent,
        boolean unread) {}
