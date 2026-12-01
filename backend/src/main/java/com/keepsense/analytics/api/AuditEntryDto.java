package com.keepsense.analytics.api;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Запись журнала (FR-AUD-2): фильтры по событию, пользователю, объекту и периоду. */
public record AuditEntryDto(
        UUID id,
        Instant at,
        UUID actorId,
        String actorName,
        String eventType,
        String objectType,
        String objectId,
        Map<String, Object> details,
        String ip) {}
