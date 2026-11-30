package com.keepsense.actions.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Бюджет с остатками (FR-BUD-2). {@code reserved} — утверждённые премии, {@code spent} — выполненные;
 * {@code remaining = limit − reserved − spent} (может стать отрицательным, если владелец утвердил сверх бюджета).
 */
public record BudgetDto(
        UUID id,
        UUID departmentId,
        String departmentName,
        LocalDate periodStart,
        LocalDate periodEnd,
        BigDecimal limit,
        BigDecimal reserved,
        BigDecimal spent,
        BigDecimal remaining,
        String currency,
        boolean overBudget) {}