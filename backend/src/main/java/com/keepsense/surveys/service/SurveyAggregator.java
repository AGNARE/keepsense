package com.keepsense.surveys.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Map;

/**
 * Агрегаты пульса (FR-SRV-6): средний индекс, средний по вопросу, доля ответивших и порог группы.
 *
 * <p>Порог группы — обязательное правило приватности: руководитель видит агрегат только при размере группы
 * ≥ {@code surveys.minGroupSize} (по умолчанию 5, ТЗ 16.7). Логика вынесена в чистые функции и покрыта unit-тестом.
 */
public final class SurveyAggregator {

    private SurveyAggregator() {}

    /** Средний индекс 1–5 по всем ответам; {@code null} — ответов нет (не выдумываем значение). */
    public static Double averageIndex(Collection<Map<String, Integer>> responses) {
        double sum = 0;
        int count = 0;
        for (Map<String, Integer> response : responses) {
            for (Integer value : response.values()) {
                if (value != null) {
                    sum += value;
                    count++;
                }
            }
        }
        return count == 0 ? null : round(sum / count);
    }

    /** Средний балл по вопросу; {@code null} — на вопрос никто не ответил. */
    public static Double averageQuestion(Collection<Map<String, Integer>> responses, String questionId) {
        double sum = 0;
        int count = 0;
        for (Map<String, Integer> response : responses) {
            Integer value = response.get(questionId);
            if (value != null) {
                sum += value;
                count++;
            }
        }
        return count == 0 ? null : round(sum / count);
    }

    /** Порог группы (FR-SRV-6): агрегат показывается только при размере группы не меньше порога. */
    public static boolean visible(int respondents, int minGroupSize) {
        return respondents >= Math.max(1, minGroupSize);
    }

    /** Доля ответивших 0–1 с тремя знаками; 0, если приглашать было некого. */
    public static double responseRate(int respondents, int invited) {
        if (invited <= 0) {
            return 0.0;
        }
        return BigDecimal.valueOf((double) respondents / invited)
                .setScale(3, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
