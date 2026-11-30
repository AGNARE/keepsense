package com.keepsense.signals.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Отсутствие в API (FR-SIG-3). Причины и диагнозы не передаются и не хранятся. */
public record AbsenceDto(
        UUID id,
        UUID employeeId,
        String employeeName,
        LocalDate dateFrom,
        LocalDate dateTo,
        String type,
        Instant createdAt,
        Instant updatedAt,
        long version) {}
