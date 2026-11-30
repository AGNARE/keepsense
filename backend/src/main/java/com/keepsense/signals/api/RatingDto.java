package com.keepsense.signals.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Оценка руководителя за месяц (FR-SIG-4). */
public record RatingDto(
        UUID employeeId,
        String employeeName,
        LocalDate period,
        Integer rating,
        String comment,
        Instant updatedAt) {}
