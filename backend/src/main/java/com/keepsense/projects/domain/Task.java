package com.keepsense.projects.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Задача проекта (FR-PRJ-2). Физического удаления нет — только {@code archived_at} (FR-PRJ-4).
 *
 * <p>{@code reopen_count} увеличивается при выходе из {@code DONE} (FR-PRJ-3), {@code completed_at}
 * заполняется при входе в {@code DONE} и очищается при переоткрытии — так KPI (5.3) видит только
 * действительно завершённые задачи.
 */
@Getter
@Setter
@Entity
@Table(name = "task")
public class Task extends BaseEntity {

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(length = 4000)
    private String description;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskPriority priority = TaskPriority.NORMAL;

    @Column(name = "estimate_hours", precision = 5, scale = 1)
    private BigDecimal estimateHours;

    @Column(name = "planned_start")
    private LocalDate plannedStart;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskStatus status = TaskStatus.TODO;

    @Column(name = "reopen_count", nullable = false)
    private int reopenCount;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "external_id", length = 120)
    private String externalId;

    public boolean isArchived() {
        return archivedAt != null;
    }

    public boolean isOpen() {
        return status != TaskStatus.DONE;
    }

    public boolean isOverdue(LocalDate today) {
        return dueDate != null && status != TaskStatus.DONE && dueDate.isBefore(today);
    }
}
