package com.keepsense.projects.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Проект в API (FR-PRJ-1). Сущность наружу не отдаётся (правило 5). */
public record ProjectDto(
        UUID id,
        String name,
        String description,
        UUID ownerId,
        String ownerName,
        LocalDate plannedStart,
        LocalDate plannedEnd,
        String status,
        List<MemberDto> members,
        int totalTasks,
        int openTasks,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    /** Участник проекта: имя нужно доске и карточке, идентификатор — фильтрам. */
    public record MemberDto(UUID employeeId, String fullName) {}
}
