package com.keepsense.actions.api;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Создание/изменение бюджета (FR-BUD-1). {@code departmentId = null} — вся организация. */
public record BudgetRequest(
        UUID departmentId,
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        @NotNull @DecimalMin("0.00") BigDecimal amount,
        String currency) {}