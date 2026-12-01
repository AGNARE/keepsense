package com.keepsense.oneonone.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Встреча 1:1 (FR-1ON1-4). {@code notes} присутствует только у автора встречи: остальные видят факт, дату и статус.
 */
public record OneOnOneDto(
        UUID id,
        UUID employeeId,
        String employeeName,
        UUID organizerId,
        String organizerName,
        Instant scheduledAt,
        String topic,
        String status,
        String notes,
        Instant completedAt,
        boolean lateConfirmed) {}
