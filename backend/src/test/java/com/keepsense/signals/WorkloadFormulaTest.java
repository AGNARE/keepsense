package com.keepsense.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.keepsense.projects.ProjectsFacade;
import com.keepsense.signals.service.formula.WorkloadFormula;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Нагрузка и переработки (ТЗ 5.2, 5.4): отсутствия, нулевая ёмкость, порог нормы. */
class WorkloadFormulaTest {

    private static List<LocalDate> workingDays(int count) {
        List<LocalDate> days = new ArrayList<>();
        LocalDate date = LocalDate.of(2026, 3, 2); // понедельник
        while (days.size() < count) {
            if (date.getDayOfWeek().getValue() <= DayOfWeek.FRIDAY.getValue()) {
                days.add(date);
            }
            date = date.plusDays(1);
        }
        return days;
    }

    @Test
    void capacityExcludesAbsenceDays_FR_SIG_3() {
        List<LocalDate> days = workingDays(5);
        BigDecimal capacity = WorkloadFormula.capacity(days, new BigDecimal("8.00"), Set.of(days.get(0), days.get(1)));

        assertThat(capacity).isEqualByComparingTo("24.00");
    }

    @Test
    void capacityIsZeroWhenWholePeriodIsAbsence_FR_SIG_3() {
        List<LocalDate> days = workingDays(3);
        BigDecimal capacity = WorkloadFormula.capacity(days, new BigDecimal("8.00"), new HashSet<>(days));

        assertThat(capacity).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void workloadIndexIsNotMeasuredWhenCapacityIsZero_FR_SIG_3() {
        BigDecimal capacity = WorkloadFormula.capacity(List.of(), new BigDecimal("8.00"), Set.of());

        assertThat(capacity).isEqualByComparingTo(BigDecimal.ZERO);
        assertThatThrownBy(() -> WorkloadFormula.workloadIndex(new BigDecimal("10"), capacity))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void remainingEstimateDependsOnStatus_FR_SIG_2() {
        BigDecimal estimate = new BigDecimal("10.0");

        assertThat(WorkloadFormula.remainingEstimate(estimate, ProjectsFacade.TaskState.TODO))
                .isEqualByComparingTo("10.00");
        assertThat(WorkloadFormula.remainingEstimate(estimate, ProjectsFacade.TaskState.IN_PROGRESS))
                .isEqualByComparingTo("5.00");
        assertThat(WorkloadFormula.remainingEstimate(estimate, ProjectsFacade.TaskState.REVIEW))
                .isEqualByComparingTo("1.50");
        assertThat(WorkloadFormula.remainingEstimate(estimate, ProjectsFacade.TaskState.DONE))
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(WorkloadFormula.remainingEstimate(null, ProjectsFacade.TaskState.TODO))
                .isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void workloadIndexIsClampedToTwo_FR_SIG_2() {
        assertThat(WorkloadFormula.workloadIndex(new BigDecimal("14.00"), new BigDecimal("10.00")))
                .isCloseTo(1.4, org.assertj.core.api.Assertions.within(0.0001));
        assertThat(WorkloadFormula.workloadIndex(new BigDecimal("500.00"), new BigDecimal("10.00")))
                .isEqualTo(2.0);
        assertThat(WorkloadFormula.workloadIndex(BigDecimal.ZERO, new BigDecimal("10.00")))
                .isZero();
    }

    @Test
    void overtimeCountsOnlyHoursAboveNorm_FR_SIG_5() {
        BigDecimal norm = new BigDecimal("8.00");

        assertThat(WorkloadFormula.overtimeForDay(new BigDecimal("10.0"), norm, true))
                .isEqualByComparingTo("2.0");
        assertThat(WorkloadFormula.overtimeForDay(new BigDecimal("8.0"), norm, true))
                .isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(WorkloadFormula.overtimeForDay(new BigDecimal("6.0"), norm, true))
                .isEqualByComparingTo(BigDecimal.ZERO);
        // в нерабочий день переработкой считаются все часы (ТЗ 5.4)
        assertThat(WorkloadFormula.overtimeForDay(new BigDecimal("3.0"), norm, false))
                .isEqualByComparingTo("3.0");
    }

    @Test
    void overtimeRatioIsZeroWhenCapacityIsZero_FR_SIG_5() {
        assertThat(WorkloadFormula.overtimeRatio(new BigDecimal("4.0"), BigDecimal.ZERO)).isZero();
        assertThat(WorkloadFormula.overtimeRatio(new BigDecimal("4.0"), new BigDecimal("160.00")))
                .isCloseTo(0.025, org.assertj.core.api.Assertions.within(0.0001));
        // отношение не может превышать 1
        assertThat(WorkloadFormula.overtimeRatio(new BigDecimal("400.0"), new BigDecimal("160.00")))
                .isEqualTo(1.0);
    }
}
