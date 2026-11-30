package com.keepsense.actions.api;

import com.keepsense.actions.domain.ExitType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Фиксация ухода (FR-OUT-1): дата, тип, категория причины и комментарий. */
public record ExitRequest(
        @NotNull ExitType type,
        LocalDate leftAt,
        @Size(max = 60) String reasonCategory,
        @Size(max = 2000) String comment) {}