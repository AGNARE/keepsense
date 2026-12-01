package com.keepsense.surveys.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Порог группы и агрегаты пульса (FR-SRV-6): руководитель видит агрегат только при ≥ 5 ответивших. */
class SurveyAggregatorTest {

    @Test
    @DisplayName("Порог группы: 4 ответивших — скрыто, 5 — показано (FR-SRV-6)")
    void groupThreshold_FR_SRV_6() {
        assertThat(SurveyAggregator.visible(4, 5)).isFalse();
        assertThat(SurveyAggregator.visible(5, 5)).isTrue();
        assertThat(SurveyAggregator.visible(0, 1)).isFalse();
        assertThat(SurveyAggregator.visible(1, 1)).isTrue();
        assertThat(SurveyAggregator.visible(12, 5)).isTrue();
    }

    @Test
    @DisplayName("Средний индекс 1–5 по всем ответам и по вопросу (FR-SRV-6)")
    void averages() {
        List<Map<String, Integer>> responses = List.of(Map.of("q1", 4, "q2", 5), Map.of("q1", 3));

        assertThat(SurveyAggregator.averageIndex(responses)).isEqualTo(4.0);
        assertThat(SurveyAggregator.averageQuestion(responses, "q1")).isEqualTo(3.5);
        assertThat(SurveyAggregator.averageQuestion(responses, "q2")).isEqualTo(5.0);
        assertThat(SurveyAggregator.averageQuestion(responses, "q3")).isNull();
        assertThat(SurveyAggregator.averageIndex(List.of())).isNull();
    }

    @Test
    @DisplayName("Доля ответивших: 0 при отсутствии приглашённых, 3 знака (FR-SRV-6)")
    void responseRate() {
        assertThat(SurveyAggregator.responseRate(3, 10)).isEqualTo(0.3);
        assertThat(SurveyAggregator.responseRate(0, 0)).isEqualTo(0.0);
        assertThat(SurveyAggregator.responseRate(2, 3)).isEqualTo(0.667);
    }
}
