package com.keepsense.projects.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Задача в API (FR-PRJ-2, FR-PRJ-9).
 *
 * <p>Коды перечислений отдаются как есть — клиент переводит их сам (раздел 6.6). Часы — число,
 * а не строка: это количество, а не деньги.
 */
public record TaskDto(
        UUID id,
        UUID projectId,
        String projectName,
        String title,
        String description,
        UUID assigneeId,
        String assigneeName,
        String priority,
        Double estimateHours,
        LocalDate plannedStart,
        LocalDate dueDate,
        String status,
        int reopenCount,
        Instant completedAt,
        Instant archivedAt,
        boolean overdue,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    /** Задача вместе с историей изменений ({@code GET /tasks/{id}}). */
    public record Detail(TaskDto task, List<TaskEventDto> history) {}
}
