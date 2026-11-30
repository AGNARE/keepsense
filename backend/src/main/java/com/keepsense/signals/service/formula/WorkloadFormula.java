package com.keepsense.signals.service.formula;

import com.keepsense.projects.ProjectsFacade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

/**
 * Формулы нагрузки и переработок (ТЗ 5.2, 5.4). Чистые функции — без Spring и базы,
 * чтобы правила «ёмкость с отсутствиями» и «переработка только сверх нормы» были покрыты unit-тестами.
 */
public final class WorkloadFormula {

    /** Значение по умолчанию, если ёмкость нулевая (ТЗ 5.1, п. 2). */
    public static final double DEFAULT_WORKLOAD_INDEX = 0.7;

    public static final double MAX_WORKLOAD_INDEX = 2.0;

    public static final BigDecimal TODO_FACTOR = BigDecimal.ONE;
    public static final BigDecimal IN_PROGRESS_FACTOR = new BigDecimal("0.5");
    public static final BigDecimal REVIEW_FACTOR = new BigDecimal("0.15");

    private WorkloadFormula() {}

    /** Остаток оценки по статусу задачи (5.2): TODO=1.0, IN_PROGRESS=0.5, REVIEW=0.15, DONE=0. */
    public static BigDecimal remainingEstimate(BigDecimal estimateHours, ProjectsFacade.TaskState state) {
        if (estimateHours == null || state == null || state == ProjectsFacade.TaskState.DONE) {
            return BigDecimal.ZERO;
        }
        BigDecimal factor =
                switch (state) {
                    case TODO -> TODO_FACTOR;
                    case IN_PROGRESS -> IN_PROGRESS_FACTOR;
                    case REVIEW -> REVIEW_FACTOR;
                    case DONE -> BigDecimal.ZERO;
                };
        return estimateHours.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Ёмкость интервала: сумма нормы часов по рабочим дням минус дни отсутствия (5.2, FR-SIG-3).
     *
     * @param workingDays рабочие дни интервала (без праздников и выходных)
     * @param absenceDays дни отсутствия внутри интервала
     */
    public static BigDecimal capacity(
            Collection<LocalDate> workingDays, BigDecimal hoursPerDay, Set<LocalDate> absenceDays) {
        if (workingDays == null || workingDays.isEmpty() || hoursPerDay == null) {
            return BigDecimal.ZERO;
        }
        Set<LocalDate> absences = absenceDays == null ? Set.of() : absenceDays;
        long productiveDays =
                workingDays.stream().filter(day -> !absences.contains(day)).count();
        return hoursPerDay.multiply(BigDecimal.valueOf(productiveDays)).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * {@code workload_index = clamp(open_hours / capacity, 0, 2)}.
     *
     * @throws IllegalArgumentException если ёмкость не положительна — вызывающий обязан проверить
     *     и не считать признак «по факту» (ТЗ 5.2)
     */
    public static double workloadIndex(BigDecimal openHours, BigDecimal capacityHours) {
        if (capacityHours == null || capacityHours.signum() <= 0) {
            throw new IllegalArgumentException("Ёмкость должна быть положительной");
        }
        BigDecimal open = openHours == null ? BigDecimal.ZERO : openHours;
        double ratio = open.doubleValue() / capacityHours.doubleValue();
        return Math.max(0.0, Math.min(MAX_WORKLOAD_INDEX, ratio));
    }

    /**
     * Переработка за день (5.4): сверх нормы в рабочий день, любые часы в нерабочий.
     * Часы в дни отсутствия не учитываются — вызывающий их пропускает.
     */
    public static BigDecimal overtimeForDay(BigDecimal hours, BigDecimal normHours, boolean workingDay) {
        BigDecimal actual = hours == null ? BigDecimal.ZERO : hours;
        if (!workingDay) {
            return actual;
        }
        BigDecimal norm = normHours == null ? BigDecimal.ZERO : normHours;
        BigDecimal overtime = actual.subtract(norm);
        return overtime.signum() > 0 ? overtime : BigDecimal.ZERO;
    }

    /** {@code overtime_ratio = переработка / ёмкость 30 дней}, 0 при нулевой ёмкости. */
    public static double overtimeRatio(BigDecimal overtimeHours, BigDecimal capacityHours) {
        if (capacityHours == null || capacityHours.signum() <= 0) {
            return 0.0;
        }
        BigDecimal overtime = overtimeHours == null ? BigDecimal.ZERO : overtimeHours;
        double ratio = overtime.doubleValue() / capacityHours.doubleValue();
        return Math.max(0.0, Math.min(1.0, ratio));
    }
}
