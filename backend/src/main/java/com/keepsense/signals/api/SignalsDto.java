package com.keepsense.signals.api;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Признаки сотрудника и покрытие (FR-SIG-6, 5.1).
 *
 * <p>Индивидуальный риск здесь не отдаётся: сотрудник видит только свои признаки (BR-PRIV-1),
 * руководитель и HR — признаки без балла риска (балл живёт в модуле {@code risk}).
 */
public record SignalsDto(
        UUID employeeId,
        Instant computedAt,
        Map<String, Double> features,
        Map<String, Boolean> measured,
        int coverage,
        int featureSchemaVersion) {}
