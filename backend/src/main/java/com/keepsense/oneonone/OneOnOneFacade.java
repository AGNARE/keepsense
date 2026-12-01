package com.keepsense.oneonone;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Публичный интерфейс модуля {@code oneonone} (правило 2 раздела 6.3). */
public interface OneOnOneFacade {

    record MeetingInfo(
            UUID id,
            UUID employeeId,
            String employeeName,
            UUID organizerId,
            String organizerName,
            Instant scheduledAt,
            String status,
            String topic) {}

    /** Встречи, где сотрудник — участник или организатор, в интервале {@code [from, to)}. */
    List<MeetingInfo> forEmployee(UUID organizationId, UUID employeeId, Instant from, Instant to);

    /** Ближайшие встречи в области видимости руководителя (FR-1ON1-1). */
    List<MeetingInfo> forVisibleEmployees(
            UUID organizationId, java.util.Collection<UUID> employeeIds, Instant from, Instant to);
}
