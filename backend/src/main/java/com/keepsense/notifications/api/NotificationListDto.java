package com.keepsense.notifications.api;

import java.util.List;

/** Список уведомлений: последние 50 (непрочитанные и прочитанные) и число непрочитанных. */
public record NotificationListDto(List<NotificationDto> items, long unread) {}
