package com.keepsense.signals.api;

/** Сводка покрытия данных по организации для «Моей очереди» (5.1, 5.6). */
public record CoverageDto(
        int employees,
        int withSnapshot,
        int sufficient,
        int insufficient,
        double averageCoverage,
        int minCoverage,
        int featureSchemaVersion) {}
