package com.keepsense.projects.service;

import com.keepsense.projects.ProjectsFacade;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskEventType;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.repo.ProjectRepository;
import com.keepsense.projects.repo.TaskEventRepository;
import com.keepsense.projects.repo.TaskRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link ProjectsFacade}: только чтение данных, нужных модулю {@code signals}. */
@Service
@Transactional(readOnly = true)
public class ProjectsFacadeImpl implements ProjectsFacade {

    private static final Set<TaskStatus> OPEN_STATUSES =
            Set.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS, TaskStatus.REVIEW);

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final TaskEventRepository taskEventRepository;

    public ProjectsFacadeImpl(
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            TaskEventRepository taskEventRepository) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.taskEventRepository = taskEventRepository;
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
