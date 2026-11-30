package com.keepsense.signals.service.formula;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Формула KPI (ТЗ 5.3). Вынесена в чистую функцию, чтобы правила перенормировки весов
 * проверялись unit-тестом без базы и Spring.
 */
public final class KpiFormula {

    private KpiFormula() {}

    /** Фактически применённые веса (сумма = 1). */
    public record Weights(double time, double reopen, double rating) {}

    public record Result(double kpi, Weights weights, boolean managerRatingMissing) {}

    /**
     * KPI = 100 × (w_time × on_time + w_reopen × (1 − reopen) + w_rating × rating_norm).
     *
     * <p>Если оценки руководителя нет, её вес переносится на два оставшихся пропорционально
     * (ТЗ 5.3, решение 16.6): {@code w_time/(w_time+w_reopen)} и {@code w_reopen/(w_time+w_reopen)}.
     *
     * @param ratingNorm {@code (rating − 1) / 4} или {@code null}, если оценки нет
     */
    public static Result compute(
            double onTimeRate,
            double reopenRate,
            Double ratingNorm,
            double weightTime,
            double weightReopen,
            double weightRating) {

        boolean managerRatingMissing = ratingNorm == null;
        double time = Math.max(0.0, weightTime);
        double reopen = Math.max(0.0, weightReopen);
        double rating = managerRatingMissing ? 0.0 : Math.max(0.0, weightRating);

        double sum = time + reopen + rating;
        if (sum <= 0.0) {
            // Все веса нулевые (некорректная настройка): не делим на ноль, считаем по равным долям.
            time = 0.5;
            reopen = 0.5;
            rating = 0.0;
            sum = 1.0;
        }
        double wTime = time / sum;
        double wReopen = reopen / sum;
        double wRating = rating / sum;

        double normalizedRating = managerRatingMissing ? 0.0 : clamp01(ratingNorm);
        double kpi = 100.0
                * (wTime * clamp01(onTimeRate)
                        + wReopen * (1.0 - clamp01(reopenRate))
                        + wRating * normalizedRating);

        return new Result(
                round(clamp(kpi, 0.0, 100.0), 2),
                new Weights(round(wTime, 4), round(wReopen, 4), round(wRating, 4)),
                managerRatingMissing);
    }

    /** Отношение переоткрытых к завершённым не может превышать 1. */
    public static double reopenRate(long reopenedTasks, long completedTasks) {
        if (completedTasks <= 0) {
            return 0.0;
        }
        return clamp01((double) reopenedTasks / completedTasks);
    }

    /** {@code (rating − 1) / 4} для шкалы 1–5. */
    public static double ratingNorm(int rating) {
        return clamp01((rating - 1) / 4.0);
    }

    public static BigDecimal toBigDecimal(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    private static double clamp01(double value) {
        return clamp(value, 0.0, 1.0);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
