package com.keepsense.projects.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** План-график проекта: полосы задач, сгруппированные по исполнителю (FR-PRJ-6). */
public record TimelineDto(ProjectDto project, LocalDate from, LocalDate to, List<Group> groups) {

    public record Group(UUID assigneeId, String assigneeName, List<Bar> tasks) {}

    public record Bar(
            UUID id,
            String title,
            String status,
            String priority,
            LocalDate plannedStart,
            LocalDate dueDate,
            boolean overdue) {}
}
