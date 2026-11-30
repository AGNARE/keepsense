package com.keepsense.signals.service.port;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Порт статистики встреч 1:1 для признака {@code missed_1on1_ratio} (ТЗ 5.1, п. 6).
 *
 * <p>Модуль {@code oneonone} появится позже; до него порт возвращает нули, и признак не считается
 * «по факту» (значение 0.0). {@code CANCELLED} встречи в статистику не попадают.
 */
public interface OneOnOneStatsPort {

    record Stats(int completed, int missed) {}

    Stats stats(UUID organizationId, UUID employeeId, LocalDate from, LocalDate to);
}
