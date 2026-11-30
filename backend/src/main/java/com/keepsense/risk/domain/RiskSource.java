package com.keepsense.risk.domain;

/** Источник расчёта: ML-сервис или локальный fallback (FR-RSK-8). */
public enum RiskSource {
    ML,
    FALLBACK
}
