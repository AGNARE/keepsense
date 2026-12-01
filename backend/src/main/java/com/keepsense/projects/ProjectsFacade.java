package com.keepsense.projects;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code projects} (правило 2 раздела 6.3).
 *
 * <p>Модуль {@code signals} получает отсюда задачи для расчёта нагрузки (5.2) и KPI (5.3), не обращаясь
 * к сущностям и репозиториям проектов. Перечисления модуля наружу не отдаются — в контракте только
 * {@link TaskState}, чтобы у вызывающей стороны не появлялось зависимости от {@code projects.domain}.
 */
public interface ProjectsFacade {

    enum TaskState {
        TODO,
        IN_PROGRESS,
        REVIEW,
        DONE
    }

    record TaskInfo(
            UUID id,
            UUID projectId,
            String title,
            UUID assigneeId,
            TaskState state,
            BigDecimal estimateHours,
            LocalDate plannedStart,
            LocalDate dueDate,
            Instant completedAt,
            int reopenCount,
            boolean archived) {}

    record ProjectInfo(UUID id, String name, UUID ownerId, boolean archived) {}

    /** Открытые (TODO/IN_PROGRESS/REVIEW) неархивные задачи исполнителя — для нагрузки. */
    List<TaskInfo> openTasks(UUID organizationId, UUID employeeId);

    /** Задачи, завершённые в интервале {@code [from, to)}, — для KPI за месяц. */
    List<TaskInfo> completedBetween(UUID organizationId, UUID employeeId, Instant from, Instant to);

    /** Сколько задач исполнителя переоткрыто в интервале {@code [from, to)} — для reopen_rate. */
    int reopenedTasksBetween(UUID organizationId, UUID employeeId, Instant from, Instant to);

    Optional<TaskInfo> findTask(UUID organizationId, UUID taskId);

    /** Задачи по идентификаторам (названия для записей часов) — одна выборка вместо N+1. */
    List<TaskInfo> findTasks(UUID organizationId, java.util.Collection<UUID> taskIds);

    Optional<ProjectInfo> findProject(UUID organizationId, UUID projectId);

    /** Открытые задачи набора сотрудников — блок «Мои задачи» у руководителя (FR-HOME-1). */
    List<TaskInfo> openTasksFor(UUID organizationId, java.util.Collection<UUID> employeeIds);
}
