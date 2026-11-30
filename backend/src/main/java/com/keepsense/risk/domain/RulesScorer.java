package com.keepsense.risk.domain;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Детерминированный алгоритм {@code RULES} (ТЗ 9.8) — Java-реализация, идентичная ML-сервису.
 *
 * <p>Используется как fallback при недоступности ML (FR-RSK-8) и как эталон для контрактного теста
 * {@code docs/ml-contract/test-vectors.json}. Веса и параметры формул обязаны совпадать с ML: контрактный тест
 * сверяет их с файлом векторов, поэтому расхождение ловится на сборке, а не в продакшене.
 */
public final class RulesScorer {

    public static final List<String> FEATURES = List.of(
            "salary_ratio", "workload_index", "kpi_score", "tenure_months", "satisfaction", "missed_1on1_ratio",
            "overtime_ratio");

    /** Веса компонент (сумма = 1). Значения — из ТЗ 9.8 и ml-contract. */
    public static final Map<String, Double> WEIGHTS = weights();

    /** Медианы обучающей выборки: нужны для объяснения (ТЗ 9.5). */
    public static final Map<String, Double> BASELINES = baselines();

    private RulesScorer() {}

    private static Map<String, Double> weights() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("salary_ratio", 0.15);
        map.put("workload_index", 0.22);
        map.put("kpi_score", 0.10);
        map.put("tenure_months", 0.08);
        map.put("satisfaction", 0.25);
        map.put("missed_1on1_ratio", 0.10);
        map.put("overtime_ratio", 0.10);
        return Map.copyOf(map);
    }

    private static Map<String, Double> baselines() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("salary_ratio", 1.004037);
        map.put("workload_index", 0.851593);
        map.put("kpi_score", 62.388438);
        map.put("tenure_months", 23.0);
        map.put("satisfaction", 0.561592);
        map.put("missed_1on1_ratio", 0.139263);
        map.put("overtime_ratio", 0.112819);
        return Map.copyOf(map);
    }

    /** Вероятность по правилам: сумма «вес × нормированный признак», значения 0..1. */
    public static double probability(Map<String, Double> features) {
        double salaryGap = clamp((1.0 - value(features, "salary_ratio")) / 0.5, 0, 1);
        double workload = clamp((value(features, "workload_index") - 0.6) / 0.8, 0, 1);
        double lowKpi = clamp((70.0 - value(features, "kpi_score")) / 50.0, 0, 1);
        double shortTenure = clamp((18.0 - value(features, "tenure_months")) / 18.0, 0, 1);
        double lowSatisfaction = clamp((0.6 - value(features, "satisfaction")) / 0.6, 0, 1);
        double missed = clamp(value(features, "missed_1on1_ratio"), 0, 1);
        double overtime = clamp(value(features, "overtime_ratio") / 0.3, 0, 1);

        double probability = WEIGHTS.get("salary_ratio") * salaryGap
                + WEIGHTS.get("workload_index") * workload
                + WEIGHTS.get("kpi_score") * lowKpi
                + WEIGHTS.get("tenure_months") * shortTenure
                + WEIGHTS.get("satisfaction") * lowSatisfaction
                + WEIGHTS.get("missed_1on1_ratio") * missed
                + WEIGHTS.get("overtime_ratio") * overtime;
        return clamp(probability, 0, 1);
    }

    /**
     * Вклады признаков в процентных пунктах (ТЗ 9.5, occlusion): изменение вероятности при замене признака
     * на медиану обучения. Возвращает все 7 признаков в порядке {@link #FEATURES}.
     */
    public static Map<String, Double> contributions(Map<String, Double> features) {
        double baseProbability = probability(features);
        Map<String, Double> result = new LinkedHashMap<>();
        for (String feature : FEATURES) {
            Map<String, Double> replaced = new LinkedHashMap<>(features);
            replaced.put(feature, BASELINES.get(feature));
            result.put(feature, (baseProbability - probability(replaced)) * 100.0);
        }
        return result;
    }

    public static String direction(double contributionPp) {
        return contributionPp > 0 ? "UP" : "DOWN";
    }

    private static double value(Map<String, Double> features, String key) {
        Double value = features.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Отсутствует признак: " + key);
        }
        return value;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
