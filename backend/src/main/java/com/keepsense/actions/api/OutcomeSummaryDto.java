package com.keepsense.actions.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * «Результаты мер» (FR-OUT-3, 5.10). Обязательные части: размеры групп сравнения и оговорка
 * «корреляция, не причинность».
 */
public record OutcomeSummaryDto(
        int periodMonths,
        Instant generatedAt,
        List<TypeStat> byType,
        CostStat costs,
        List<GroupCompare> comparison,
        ModelQuality modelQuality,
        String disclaimer) {

    /** Эффективность по типу действия (и виду меры для мер удержания). */
    public record TypeStat(
            String type,
            String typeTitle,
            String measureTypeCode,
            String measureTypeTitle,
            long total,
            long done,
            long effective,
            long partial,
            long notEffective,
            long unknown,
            double effectiveRate,
            Double avgRiskDelta30,
            Double avgRiskDelta60,
            Double avgRiskDelta90,
            long overBudget,
            BigDecimal cost) {}

    /** Затраты по бюджету за период. */
    public record CostStat(
            BigDecimal limit, BigDecimal reserved, BigDecimal spent, BigDecimal remaining, String currency) {}

    /** Группа сравнения: получили меру / имели HIGH без действия (5.10). */
    public record GroupCompare(
            String group,
            String title,
            long size,
            Double retention6m,
            Double retention12m) {}

    /** Качество модели: доля ушедших, у кого за 90 дней до ухода был HIGH (FR-OUT-3). */
    public record ModelQuality(
            long exits,
            long exitsWithHigh90d,
            Double highBeforeExitRate,
            long actionsWithFollowup,
            Double avgRiskDelta90) {}
}