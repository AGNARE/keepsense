package com.keepsense.signals.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Запись часов в API (FR-SIG-1). Часы — число: это количество, а не деньги. */
public record TimeEntryDto(
        UUID id,
        UUID employeeId,
        String employeeName,
        LocalDate date,
        Double hours,
        String source,
        UUID taskId,
        String taskTitle,
        Instant createdAt,
        Instant updatedAt,
        long version) {}
