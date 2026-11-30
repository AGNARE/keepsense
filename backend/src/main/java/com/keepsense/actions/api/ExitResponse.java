package com.keepsense.actions.api;

import java.time.LocalDate;
import java.util.UUID;

/** Результат фиксации ухода: что закрыто и какой уровень риска был за 90 дней до ухода. */
public record ExitResponse(
        UUID exitEventId,
        UUID employeeId,
        LocalDate leftAt,
        String riskLevel90dBefore,
        int cancelledActions,
        boolean accountBlocked) {}