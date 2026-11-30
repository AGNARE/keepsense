package com.keepsense.signals.service.port;

import java.time.LocalDate;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Порт удовлетворённости для признака {@code satisfaction} (ТЗ 5.1, п. 5; FR-SRV-7).
 *
 * <p>Модуль опросов появится на следующем этапе и заменит реализацию по умолчанию (пустые данные →
 * значение 0.5 и признак «не по факту»). Порт нужен, чтобы {@code signals} не зависел от {@code surveys}.
 */
public interface SatisfactionPort {

    /** Средняя оценка пульса (1–5) по ответам сотрудника за интервал; пусто — данных нет. */
    OptionalDouble averageLikert(UUID organizationId, UUID employeeId, LocalDate from, LocalDate to);
}
