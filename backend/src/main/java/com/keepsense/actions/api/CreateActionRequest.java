package com.keepsense.actions.api;

import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.RewardLevel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Создание действия (FR-ACT-2).
 *
 * <p>{@code description} — обоснование, не короче 10 символов. {@code rewardLevel} обязателен для премии:
 * сумму считает сервер, клиент её не присылает (BR-ACT-4). {@code force} + {@code reason} — подтверждение
 * «создать ещё одно» при дубле (FR-ACT-5).
 */
public record CreateActionRequest(
        @NotNull UUID employeeId,
        @NotNull ActionType type,
        String measureTypeCode,
        @NotBlank @Size(max = 300) String title,
        @NotBlank @Size(min = 10, max = 4000) String description,
        UUID responsibleId,
        LocalDate dueDate,
        RewardLevel rewardLevel,
        String reason,
        Boolean force,
        String forceReason) {}