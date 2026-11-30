package com.keepsense.actions.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Действие в API. Один record с {@code null} в недоступных ролях полях: глобальная настройка Jackson
 * ({@code non_null}) не отдаёт их в JSON вовсе (6.6: «поля отсутствуют, а не null»).
 *
 * <p>Руководитель не видит {@code amount} (BR-ACT-4, 3.5), сотрудник — {@code basis}, решение и служебные поля
 * (FR-ACT-11). Разные наборы полей собирает {@code ActionMapper} по области видимости, а не клиент.
 */
public record ActionDto(
        UUID id,
        UUID employeeId,
        String employeeName,
        String type,
        String measureTypeCode,
        String measureTypeTitle,
        String title,
        String description,
        UUID proposedBy,
        String proposedByName,
        UUID responsibleId,
        String responsibleName,
        LocalDate dueDate,
        String rewardLevel,
        BigDecimal amount,
        String currency,
        String status,
        UUID decidedBy,
        String decidedByName,
        Instant decidedAt,
        String decisionComment,
        String outcome,
        String outcomeComment,
        Instant doneAt,
        boolean overBudget,
        boolean selfApproved,
        JsonNode basis,
        UUID budgetId,
        Instant createdAt,
        Instant updatedAt,
        boolean overdue) {}