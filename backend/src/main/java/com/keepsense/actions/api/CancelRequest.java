package com.keepsense.actions.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Отмена действия: комментарий обязателен (FR-ACT-3). */
public record CancelRequest(@NotBlank @Size(max = 2000) String comment) {}