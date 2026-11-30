package com.keepsense.risk.domain;

/** Причина пересчёта (FR-RSK-2). */
public enum RiskTrigger {
    NIGHTLY,
    EVENT,
    MANUAL,
    SETTINGS,
    IMPORT
}
