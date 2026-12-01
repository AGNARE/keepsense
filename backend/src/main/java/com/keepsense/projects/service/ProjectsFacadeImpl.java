package com.keepsense.projects.service;

import com.keepsense.projects.ProjectsFacade;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskEvent;
import com.keepsense.projects.domain.TaskEventType;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.repo.ProjectRepository;
import com.keepsense.projects.repo.TaskEventRepository;
import com.keepsense.projects.repo.TaskRepository;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Реализация {@link ProjectsFacade}: чтение данных для модуля {@code signals} и запись строк импорта CSV.
 *
 * <p>Методы импорта не проверяют права: их проверяет модуль {@code imports} один раз на файл
 * ({@code import.run} + {@code task.write}). Здесь нет {@code AccessPolicy}, потому что импорт выполняется
 * в фоновом потоке без SecurityContext — организация приходит параметром.
 */
@Service
@Transactional(readOnly = true)
public class ProjectsFacadeImpl implements ProjectsFacade {

    private static final Set<TaskStatus> OPEN_STATUSES =
            Set.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.REVIEW);

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final TaskEventRepository taskEventRepository;
    private final ApplicationEventPublisher events;

    public ProjectsFacadeImpl(
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            TaskEventRepository taskEventRepository,
            ApplicationEventPublisher events) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.taskEventRepository = taskEventRepository;
        this.events = events;
    }

    @Override
    public List<TaskInfo> openTasks(UUID organizationId, UUID employeeId) {
        if (employeeId == null) {
            return List.of();
        }
        return taskRepository
                .findByOrganizationIdAndAssigneeIdAndArchivedAtIsNullAndStatusIn(organizationId, employeeId, OPEN_STATUSES)
                .stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public List<TaskInfo> completedBetween(UUID organizationId, UUID employeeId, Instant from, Instant to) {
        if (employeeId == null) {
            return List.of();
        }
        return taskRepository
                .findByOrganizationIdAndAssigneeIdAndCompletedAtGreaterThanEqualAndCompletedAtLessThan(
                        organizationId, employeeId, from, to)
                .stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public int reopenedTasksBetween(UUID organizationId, UUID employeeId, Instant from, Instant to) {
        if (employeeId == null) {
            return 0;
        }
        return (int) taskEventRepository.countDistinctTasksByType(
                organizationId, employeeId, TaskEventType.REOPENED, from, to);
    }

    @Override
    public Optional<TaskInfo> findTask(UUID organizationId, UUID taskId) {
        return taskRepository.findByIdAndOrganizationId(taskId, organizationId).map(this::toInfo);
    }

    @Override
    public List<TaskInfo> findTasks(UUID organizationId, java.util.Collection<UUID> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return List.of();
        }
        return taskRepository.findByOrganizationIdAndIdIn(organizationId, taskIds).stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public Optional<ProjectInfo> findProject(UUID organizationId, UUID projectId) {
        return projectRepository
                .findByIdAndOrganizationId(projectId, organizationId)
                .map(project -> new ProjectInfo(
                        project.getId(), project.getName(), project.getOwnerId(), project.isArchived()));
    }

    @Override
    public List<TaskInfo> openTasksFor(UUID organizationId, java.util.Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return List.of();
        }
        return taskRepository
                .findByOrganizationIdAndAssigneeIdInAndArchivedAtIsNullAndStatusIn(
                        organizationId, employeeIds, OPEN_STATUSES)
                .stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public Optional<ProjectInfo> findProjectByName(UUID organizationId, String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return projectRepository
                .findFirstByOrganizationIdAndNameIgnoreCase(organizationId, name.trim())
                .map(project -> new ProjectInfo(
                        project.getId(), project.getName(), project.getOwnerId(), project.isArchived()));
    }

    @Override
    public Optional<TaskInfo> findTaskByExternalId(UUID organizationId, String externalId) {
        if (externalId == null || externalId.isBlank()) {
            return Optional.empty();
        }
        return taskRepository
                .findByOrganizationIdAndExternalId(organizationId, externalId.trim())
                .map(this::toInfo);
    }

    @Override
    @Transactional
    public TaskInfo createImportedTask(UUID organizationId, ImportedTask imported) {
        Task task = new Task();
        task.setOrganizationId(organizationId);
        applyImported(task, imported);
        Task saved = taskRepository.save(task);
        recordEvent(saved, TaskEventType.CREATED, null, saved.getStatus().name());
        publish(saved);
        return toInfo(saved);
    }

    @Override
    @Transactional
    public TaskInfo updateImportedTask(UUID organizationId, UUID taskId, ImportedTask imported) {
        Task task = taskRepository
                .findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Задача не найдена"));
        TaskStatus previous = task.getStatus();
        applyImported(task, imported);
        if (previous == TaskStatus.DONE && task.getStatus() != TaskStatus.DONE) {
            task.setReopenCount(task.getReopenCount() + 1);
            recordEvent(task, TaskEventType.REOPENED, previous.name(), task.getStatus().name());
        }
        Task saved = taskRepository.save(task);
        recordEvent(saved, TaskEventType.UPDATED, previous.name(), saved.getStatus().name());
        publish(saved);
        return toInfo(saved);
    }

    // ------------------------------------------------------------------ внутреннее

    private void applyImported(Task task, ImportedTask imported) {
        task.setProjectId(imported.projectId());
        task.setTitle(imported.title());
        task.setDescription(imported.description());
        task.setAssigneeId(imported.assigneeId());
        task.setPriority(imported.priority() == null
                ? TaskPriority.NORMAL
                : TaskPriority.valueOf(imported.priority()));
        task.setEstimateHours(
                imported.estimateHours() == null
                        ? null
                        : imported.estimateHours().setScale(1, RoundingMode.HALF_UP));
        task.setPlannedStart(imported.plannedStart());
        task.setDueDate(imported.dueDate());
        TaskStatus status = imported.state() == null ? TaskStatus.TODO : TaskStatus.valueOf(imported.state().name());
        task.setStatus(status);
        task.setExternalId(imported.externalId());
        if (status == TaskStatus.DONE) {
            LocalDate completedOn = imported.completedOn() == null ? imported.dueDate() : imported.completedOn();
            task.setCompletedAt(
                    completedOn == null ? Instant.now() : completedOn.atStartOfDay(ZoneOffset.UTC).toInstant());
        } else {
            task.setCompletedAt(null);
        }
    }

    private void recordEvent(Task task, TaskEventType type, String from, String to) {
        TaskEvent event = new TaskEvent();
        event.setOrganizationId(task.getOrganizationId());
        event.setTaskId(task.getId());
        event.setType(type);
        event.setFromValue(from);
        event.setToValue(to);
        event.setAt(Instant.now());
        taskEventRepository.save(event);
    }

    private void publish(Task task) {
        Set<UUID> affected = new LinkedHashSet<>();
        if (task.getAssigneeId() != null) {
            affected.add(task.getAssigneeId());
        }
        if (!affected.isEmpty()) {
            events.publishEvent(new Events.TaskChanged(task.getOrganizationId(), affected));
        }
    }

    private TaskInfo toInfo(Task task) {
        return new TaskInfo(
                task.getId(),
                task.getProjectId(),
                task.getTitle(),
                task.getAssigneeId(),
                TaskState.valueOf(task.getStatus().name()),
                task.getEstimateHours(),
                task.getPlannedStart(),
                task.getDueDate(),
                task.getCompletedAt(),
                task.getReopenCount(),
                task.isArchived());
    }
}
