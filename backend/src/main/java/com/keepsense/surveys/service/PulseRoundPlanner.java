package com.keepsense.surveys.service;

import com.keepsense.surveys.domain.PulseFrequency;
import com.keepsense.surveys.domain.PulseSchedule;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/**
 * Чистое правило генерации раундов (FR-SRV-2): когда наступает очередное открытие по расписанию.
 *
 * <p>Вынесено из планировщика, чтобы проверяться unit-тестом без Spring и БД: планировщик лишь спрашивает
 * «пора открывать?» и создаёт раунд.
 */
public final class PulseRoundPlanner {

    /** Пульс открывается утром, чтобы напоминание в 10:00 попадало в открытый раунд. */
    public static final LocalTime OPEN_TIME = LocalTime.of(9, 0);

    private PulseRoundPlanner() {}

    /**
     * Пора ли открывать новый раунд.
     *
     * @param lastOpenDate дата последнего открытия или {@code null}, если раундов ещё не было
     * @param today сегодняшняя дата в часовом поясе организации
     */
    public static boolean shouldOpen(PulseSchedule schedule, LocalDate lastOpenDate, LocalDate today) {
        if (schedule == null || !schedule.isEnabled()) {
            return false;
        }
        LocalDate scheduled = scheduledDate(schedule, today);
        if (scheduled == null) {
            return false;
        }
        if (lastOpenDate == null) {
            return true;
        }
        return switch (schedule.getFrequency()) {
            case WEEKLY -> lastOpenDate.isBefore(scheduled);
            case BIWEEKLY -> !lastOpenDate.plusWeeks(2).isAfter(scheduled);
            case MONTHLY ->
                lastOpenDate.getYear() != today.getYear()
                        || lastOpenDate.getMonthValue() != today.getMonthValue();
        };
    }

    /**
     * Ближайшая дата открытия по расписанию, не позже {@code today}; {@code null} — в этом периоде ещё рано
     * (например, месячный раунд открывается в первый указанный день недели месяца).
     */
    public static LocalDate scheduledDate(PulseSchedule schedule, LocalDate today) {
        DayOfWeek target = DayOfWeek.of(schedule.getWeekday());
        if (schedule.getFrequency() == PulseFrequency.MONTHLY) {
            LocalDate first = today.withDayOfMonth(1).with(TemporalAdjusters.nextOrSame(target));
            return first.isAfter(today) ? null : first;
        }
        return today.with(TemporalAdjusters.previousOrSame(target));
    }

    public static Instant opensAt(LocalDate date, ZoneId zone) {
        return date.atTime(OPEN_TIME).atZone(zone).toInstant();
    }

    /** Окно ответа: последний день включительно, конец суток. */
    public static Instant closesAt(LocalDate date, int windowDays, ZoneId zone) {
        int days = Math.max(1, windowDays);
        return date.plusDays(days - 1L)
                .atTime(LocalTime.of(23, 59, 59))
                .atZone(zone)
                .toInstant();
    }
}
