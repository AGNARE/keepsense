package com.keepsense.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.keepsense.signals.service.formula.KpiFormula;
import org.junit.jupiter.api.Test;

/** Формула KPI (ТЗ 5.3): веса, перенормировка при отсутствии оценки, границы. */
class KpiFormulaTest {

    @Test
    void kpiUsesAllThreeWeightsWhenRatingPresent_FR_SIG_4() {
        KpiFormula.Result result = KpiFormula.compute(1.0, 0.0, 1.0, 0.5, 0.2, 0.3);

        assertThat(result.managerRatingMissing()).isFalse();
        assertThat(result.weights().time()).isEqualTo(0.5);
        assertThat(result.weights().reopen()).isEqualTo(0.2);
        assertThat(result.weights().rating()).isEqualTo(0.3);
        assertThat(result.kpi()).isEqualTo(100.0);
    }

    @Test
    void kpiRenormalizesWeightsWhenRatingMissing_FR_SIG_4() {
        KpiFormula.Result result = KpiFormula.compute(1.0, 0.0, null, 0.5, 0.2, 0.3);

        assertThat(result.managerRatingMissing()).isTrue();
        // 0.5 / (0.5 + 0.2) и 0.2 / (0.5 + 0.2); вес оценки обнулён
        assertThat(result.weights().time()).isEqualTo(0.7143);
        assertThat(result.weights().reopen()).isEqualTo(0.2857);
        assertThat(result.weights().rating()).isZero();
        assertThat(result.weights().time() + result.weights().reopen()).isCloseTo(1.0, within(0.0001));
        assertThat(result.kpi()).isEqualTo(100.0);
    }

    @Test
    void missingRatingDoesNotDropKpiToZero_FR_SIG_4() {
        // 100 × (0.7143 × 0.5 + 0.2857 × (1 − 0.2)) = 58.57
        KpiFormula.Result result = KpiFormula.compute(0.5, 0.2, null, 0.5, 0.2, 0.3);

        assertThat(result.managerRatingMissing()).isTrue();
        assertThat(result.kpi()).isCloseTo(58.57, within(0.01));
    }

    @Test
    void kpiWithRatingWeighsRatingNorm_FR_SIG_4() {
        // 100 × (0.5 × 1 + 0.2 × 1 + 0.3 × 0.5) = 85
        KpiFormula.Result result = KpiFormula.compute(1.0, 0.0, 0.5, 0.5, 0.2, 0.3);

        assertThat(result.kpi()).isCloseTo(85.0, within(0.001));
    }

    @Test
    void zeroWeightsFallBackToEqualShares_FR_SIG_4() {
        KpiFormula.Result result = KpiFormula.compute(1.0, 0.0, null, 0.0, 0.0, 0.0);

        assertThat(result.weights().time()).isEqualTo(0.5);
        assertThat(result.weights().reopen()).isEqualTo(0.5);
        assertThat(result.kpi()).isEqualTo(100.0);
    }

    @Test
    void ratingNormMapsOneToFiveScale() {
        assertThat(KpiFormula.ratingNorm(1)).isZero();
        assertThat(KpiFormula.ratingNorm(3)).isEqualTo(0.5);
        assertThat(KpiFormula.ratingNorm(5)).isEqualTo(1.0);
    }

    @Test
    void reopenRateIsCappedAtOne() {
        assertThat(KpiFormula.reopenRate(3, 2)).isEqualTo(1.0);
        assertThat(KpiFormula.reopenRate(1, 4)).isEqualTo(0.25);
        assertThat(KpiFormula.reopenRate(0, 0)).isZero();
    }
}
