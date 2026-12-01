package com.keepsense.surveys.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.keepsense.surveys.domain.PulseFrequency;
import com.keepsense.surveys.domain.PulseSchedule;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Генерация раундов по частоте (FR-SRV-2): недельный, двухнедельный и месячный ритм, окно ответа.
 *
 * <p>Даты выбраны так, чтобы не зависеть от «сегодня»: 2026-03-02 — понедельник.
 */
class PulseRoundPlannerTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Bishkek");
    private static final LocalDate MONDAY = LocalDate.of(2026, 3, 2);

    private PulseSchedule schedule(PulseFrequency frequency, int weekday, int windowDays) {
        PulseSchedule schedule = new PulseSchedule();
        schedule.setFrequency(frequency);
        schedule.setWeekday((short) weekday);
        schedule.setWindowDays((short) windowDays);
        schedule.setEnabled(true);
        return schedule;
    }

    @Test
    @DisplayName("WEEKLY: раунд открывается раз в неделю в указанный день (FR-SRV-2)")
    void weeklyOpensOncePerWeek_FR_SRV_2() {
        PulseSchedule weekly = schedule(PulseFrequency.WEEKLY, 1, 2);

        assertThat(PulseRoundPlanner.shouldOpen(weekly, MONDAY.minusWeeks(1), MONDAY)).isTrue();
        assertThat(PulseRoundPlanner.shouldOpen(weekly, MONDAY, MONDAY)).isFalse();
        assertThat(PulseRoundPlanner.shouldOpen(weekly, MONDAY.minusDays(3), MONDAY)).isTrue();
        assertThat(PulseRoundPlanner.shouldOpen(weekly, null, MONDAY)).isTrue();
    }

    @Test
    @DisplayName("BIWEEKLY: следующий раунд не раньше чем через 14 дней (FR-SRV-2)")
    void biweeklyWaitsTwoWeeks_FR_SRV_2() {
        PulseSchedule biweekly = schedule(PulseFrequency.BIWEEKLY, 1, 3);

        assertThat(PulseRoundPlanner.shouldOpen(biweekly, MONDAY.minusWeeks(2), MONDAY)).isTrue();
        assertThat(PulseRoundPlanner.shouldOpen(biweekly, MONDAY.minusDays(13), MONDAY)).isFalse();
        assertThat(PulseRoundPlanner.shouldOpen(biweekly, MONDAY.minusDays(14), MONDAY)).isTrue();
    }

    @Test
    @DisplayName("MONTHLY: один раунд в календарный месяц (FR-SRV-2)")
    void monthlyOpensOncePerMonth_FR_SRV_2() {
        PulseSchedule monthly = schedule(PulseFrequency.MONTHLY, 1, 5);

        // 2026-03-02 — первый понедельник марта
        assertThat(PulseRoundPlanner.shouldOpen(monthly, LocalDate.of(2026, 2, 2), MONDAY)).isTrue();
        assertThat(PulseRoundPlanner.shouldOpen(monthly, MONDAY, MONDAY)).isFalse();
        // до первого понедельника месяца раунд ещё не наступал
        assertThat(PulseRoundPlanner.shouldOpen(monthly, null, LocalDate.of(2026, 3, 1))).isFalse();
    }

    @Test
    @DisplayName("Выключенное расписание раундов не создаёт (FR-SRV-2)")
    void disabledScheduleNeverOpens() {
        PulseSchedule weekly = schedule(PulseFrequency.WEEKLY, 1, 2);
        weekly.setEnabled(false);

        assertThat(PulseRoundPlanner.shouldOpen(weekly, null, MONDAY)).isFalse();
        assertThat(PulseRoundPlanner.shouldOpen(null, null, MONDAY)).isFalse();
    }

    @Test
    @DisplayName("Окно ответа: раунд закрывается в конце последнего дня (FR-SRV-2)")
    void windowIsInclusive() {
        Instant opens = PulseRoundPlanner.opensAt(MONDAY, ZONE);
        Instant closes = PulseRoundPlanner.closesAt(MONDAY, 2, ZONE);

        assertThat(opens).isEqualTo(MONDAY.atTime(9, 0).atZone(ZONE).toInstant());
        assertThat(closes).isEqualTo(MONDAY.plusDays(1).atTime(23, 59, 59).atZone(ZONE).toInstant());
        assertThat(closes).isAfter(opens);
        assertThat(PulseRoundPlanner.closesAt(MONDAY, 1, ZONE))
                .isEqualTo(MONDAY.atTime(23, 59, 59).atZone(ZONE).toInstant());
    }
}
