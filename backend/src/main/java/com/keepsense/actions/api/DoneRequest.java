package com.keepsense.actions.api;

import com.keepsense.actions.domain.ActionOutcome;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Завершение действия: итог и комментарий обязательны (FR-ACT-7). */
public record DoneRequest(
        @NotNull ActionOutcome outcome, @NotBlank @Size(max = 2000) String comment) {}