package com.keepsense.projects.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.projects.api.TaskDto;
import com.keepsense.projects.api.TaskEventDto;
import com.keepsense.projects.domain.Project;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskEvent;
import com.keepsense.projects.domain.TaskEventType;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.repo.TaskEventRepository;
import com.keepsense.projects.repo.TaskRepository;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.ProjectAccess;
import com.keepsense.shared.security.Role;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Задачи: создание, правка, смена статуса, архивация, история (FR-PRJ-2…FR-PRJ-7).
 *
 * <p>Права (FR-PRJ-7): {@code MANAGER} — задачи проектов команды, {@code HR} — все; {@code EMPLOYEE} —
 * только у своих задач статус, часы и описание. Каждое изменение пишется в {@code task_event},
 * после коммита публикуется {@link Events.TaskChanged} (FR-PRJ-8).
 */
@Service
@Transactional
public class TaskService {

    private static final BigDecimal MIN_ESTIMATE = new BigDecimal("0.5");
    private static final BigDecimal MAX_ESTIMATE = new BigDecimal("200");

    private final TaskRepository taskRepository;
    private final TaskEventRepository taskEventRepository;
    private final ProjectService projectService;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final ProjectMapper mapper;
    private final ApplicationEventPublisher events;

    public TaskService(
            TaskRepository taskRepository,
            TaskEventRepository taskEventRepository,
            ProjectService projectService,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            ProjectMapper mapper,
            ApplicationEventPublisher events) {
        this.taskRepository = taskRepository;
        this.taskEventRepository = taskEventRepository;
        this.projectService = projectService;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.mapper = mapper;
        this.events = events;
    }

    public record CreateCommand(
            String title,
            String description,
            UUID assigneeId,
            TaskPriority priority,
            BigDecimal estimateHours,
            LocalDate plannedStart,
            LocalDate dueDate,
            TaskStatus status) {}

    public record UpdateCommand(
            String title,
            String description,
            UUID assigneeId,
            TaskPriority priority,
            BigDecimal estimateHours,
            LocalDate plannedStart,
            LocalDate dueDate) {}

    public TaskDto create(UUID projectId, CreateCommand command) {
        Project project = projectService.requireProject(projectId);
        projectService.assertCanManage(project);
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();

        String title = requireTitle(command.title());
        BigDecimal estimate = normalizeEstimate(command.estimateHours());
        validateDates(command.plannedStart(), command.dueDate());
        UUID assigneeId = command.assigneeId();
        if (assigneeId != null && orgFacade.findEmployee(user.organizationId(), assigneeId).isEmpty()) {
            throw ApiException.validation("assigneeId", "Исполнитель не найден в организации");
        }

        Task task = new Task();
        task.setOrganizationId(user.organizationId());
        task.setProjectId(project.getId());
        task.setTitle(title);
        task.setDescription(trimToNull(command.description()));
        task.setAssigneeId(assigneeId);
        task.setPriority(command.priority() == null ? TaskPriority.NORMAL : command.priority());
        task.setEstimateHours(estimate);
        task.setPlannedStart(command.plannedStart());
        task.setDueDate(command.dueDate());
        task.setStatus(command.status() == null ? TaskStatus.TODO : command.status());
        if (task.getStatus() == TaskStatus.DONE) {
            task.setCompletedAt(Instant.now());
        }
        Task saved = taskRepository.save(task);
        recordEvent(saved, TaskEventType.CREATED, null, saved.getStatus().name());
        publishTaskChanged(saved, assigneeId);
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public TaskDto.Detail get(UUID taskId) {
        Task task = requireTask(taskId);
        assertCanRead(task);
        List<TaskEvent> history = taskEventRepository.findByTaskIdOrderByAtAsc(taskId);
        Set<UUID> actorIds = new LinkedHashSet<>();
        for (TaskEvent event : history) {
            if (event.getActorId() != null) {
                actorIds.add(event.getActorId());
            }
        }
        if (task.getAssigneeId() != null) {
            actorIds.add(task.getAssigneeId());
        }
        Map<UUID, String> names = mapper.employeeNames(task.getOrganizationId(), actorIds);
        Map<UUID, String> projectNames = Map.of();
        if (projectService.canRead(task.getProjectId())) {
            projectNames = Map.of(task.getProjectId(), projectService.requireProject(task.getProjectId()).getName());
        }
        List<TaskEventDto> events =
                history.stream().map(event -> mapper.toEventDto(event, names)).toList();
        return new TaskDto.Detail(
                mapper.toTaskDto(task, names, projectNames, mapper.today(task.getOrganizationId())), events);
    }

    public TaskDto update(UUID taskId, UpdateCommand command, Long expectedVersion) {
        Task task = requireTask(taskId);
        assertCanWrite(task);
        checkVersion(task, expectedVersion);
        boolean manage = canManageTask(task);

        if (!manage && touchesManagerOnlyFields(command)) {
            throw ApiException.accessDenied("Сотрудник может менять только описание своей задачи");
        }

        Set<UUID> affected = new HashSet<>();
        boolean genericChange = false;
        if (command.description() != null) {
            task.setDescription(trimToNull(command.description()));
            genericChange = true;
        }
        if (manage) {
            if (command.title() != null) {
                task.setTitle(requireTitle(command.title()));
                genericChange = true;
            }
            if (command.priority() != null && command.priority() != task.getPriority()) {
                task.setPriority(command.priority());
                genericChange = true;
            }
            if (command.plannedStart() != null) {
                task.setPlannedStart(command.plannedStart());
                genericChange = true;
            }
            if (command.assigneeId() != null && !command.assigneeId().equals(task.getAssigneeId())) {
                requireEmployee(task.getOrganizationId(), command.assigneeId());
                UUID previous = task.getAssigneeId();
                task.setAssigneeId(command.assigneeId());
                recordEvent(task, TaskEventType.ASSIGNEE_CHANGED, text(previous), text(command.assigneeId()));
                if (previous != null) {
                    affected.add(previous);
                }
                affected.add(command.assigneeId());
            }
            if (command.estimateHours() != null) {
                BigDecimal estimate = normalizeEstimate(command.estimateHours());
                if (task.getEstimateHours() == null || task.getEstimateHours().compareTo(estimate) != 0) {
                    recordEvent(task, TaskEventType.ESTIMATE_CHANGED, text(task.getEstimateHours()), text(estimate));
                    task.setEstimateHours(estimate);
                }
            }
            if (command.dueDate() != null && !command.dueDate().equals(task.getDueDate())) {
                recordEvent(task, TaskEventType.DUE_CHANGED, text(task.getDueDate()), text(command.dueDate()));
                task.setDueDate(command.dueDate());
            }
            validateDates(task.getPlannedStart(), task.getDueDate());
        }
        if (genericChange) {
            recordEvent(task, TaskEventType.UPDATED, null, null);
        }
        Task saved = taskRepository.save(task);
        if (saved.getAssigneeId() != null) {
            affected.add(saved.getAssigneeId());
        }
        publishTaskChanged(saved, affected.toArray(UUID[]::new));
        return toDto(saved);
    }

    /** FR-PRJ-2/FR-PRJ-3: любой переход разрешён, выход из DONE увеличивает {@code reopen_count}. */
    public TaskDto changeStatus(UUID taskId, TaskStatus status, Long expectedVersion) {
        if (status == null) {
            throw ApiException.validation("status", "Укажите статус задачи");
        }
        Task task = requireTask(taskId);
        assertCanWrite(task);
        checkVersion(task, expectedVersion);
        if (task.getStatus() == status) {
            return toDto(task);
        }
        TaskStatus previous = task.getStatus();
        task.setStatus(status);
        if (status == TaskStatus.DONE) {
            task.setCompletedAt(Instant.now());
        } else {
            task.setCompletedAt(null);
        }
        recordEvent(task, TaskEventType.STATUS_CHANGED, previous.name(), status.name());
        if (previous == TaskStatus.DONE) {
            task.setReopenCount(task.getReopenCount() + 1);
            recordEvent(task, TaskEventType.REOPENED, previous.name(), status.name());
        }
        Task saved = taskRepository.save(task);
        publishTaskChanged(saved, saved.getAssigneeId());
        return toDto(saved);
    }

    /** FR-PRJ-4: мягкое удаление. Повторная архивация идемпотентна. */
    public TaskDto archive(UUID taskId) {
        Task task = requireTask(taskId);
        assertCanManage(task);
        if (task.getArchivedAt() == null) {
            task.setArchivedAt(Instant.now());
            task = taskRepository.save(task);
            recordEvent(task, TaskEventType.ARCHIVED, null, null);
            publishTaskChanged(task, task.getAssigneeId());
        }
        return toDto(task);
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskDto> myTasks(
            TaskStatus status, UUID projectId, Boolean overdue, String query, PageQuery pageQuery) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        Page<Task> page = taskRepository.myTasks(
                user.organizationId(),
                user.employeeId(),
                status,
                projectId,
                Boolean.TRUE.equals(overdue),
                mapper.today(user.organizationId()),
                TaskStatus.DONE,
                normalizeQuery(query),
                pageQuery.toPageable());
        List<TaskDto> items = mapper.toTaskDtos(user.organizationId(), page.getContent());
        return PageResponse.of(items, page.getNumber(), page.getSize(), page.getTotalElements());
    }

    // ------------------------------------------------------------------
    // Доступ
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public boolean canManageTask(Task task) {
        return accessPolicy.has(Permission.TASK_WRITE)
                && accessPolicy.canAccessProject(task.getProjectId(), ProjectAccess.MANAGE);
    }

    @Transactional(readOnly = true)
    public void assertCanManage(Task task) {
        if (!canManageTask(task)) {
            throw ApiException.accessDenied("Недостаточно прав для управления задачами этого проекта");
        }
    }

    @Transactional(readOnly = true)
    public void assertCanRead(Task task) {
        if (!accessPolicy.has(Permission.TASK_READ)) {
            throw ApiException.accessDenied("Недостаточно прав для просмотра задач");
        }
        if (accessPolicy.scopeOf(Permission.TASK_READ) == Role.Scope.ALL) {
            return;
        }
        UUID me = accessPolicy.currentUser().employeeId();
        if (Objects.equals(me, task.getAssigneeId()) || projectService.canRead(task.getProjectId())) {
            return;
        }
        throw ApiException.accessDenied("Нет доступа к этой задаче");
    }

    /** Свою задачу сотрудник меняет (статус, часы, описание), чужую — нет (FR-PRJ-7). */
    @Transactional(readOnly = true)
    public void assertCanWrite(Task task) {
        if (canManageTask(task)) {
            return;
        }
        UUID me = accessPolicy.currentUser().employeeId();
        if (accessPolicy.has(Permission.TASK_WRITE) && Objects.equals(me, task.getAssigneeId())) {
            return;
        }
        throw ApiException.accessDenied("Можно менять только свои задачи");
    }

    // ------------------------------------------------------------------
    // Внутреннее
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Task requireTask(UUID taskId) {
        UUID organizationId = accessPolicy.currentUser().organizationId();
        return taskRepository
                .findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Задача не найдена"));
    }

    private void checkVersion(Task task, Long expectedVersion) {
        if (expectedVersion == null) {
            return;
        }
        long current = task.getVersion() == null ? 0L : task.getVersion();
        if (expectedVersion != current) {
            throw new ApiException(
                    ApiErrorCode.CONFLICT_VERSION, "Задача уже изменилась. Обновите страницу и повторите");
        }
    }

    private void recordEvent(Task task, TaskEventType type, String from, String to) {
        TaskEvent event = new TaskEvent();
        event.setOrganizationId(task.getOrganizationId());
        event.setTaskId(task.getId());
        event.setType(type);
        event.setFromValue(truncate(from));
        event.setToValue(truncate(to));
        event.setActorId(accessPolicy.currentUser().employeeId());
        event.setAt(Instant.now());
        taskEventRepository.save(event);
    }

    private void publishTaskChanged(Task task, UUID... employeeIds) {
        Set<UUID> affected = new LinkedHashSet<>();
        for (UUID employeeId : employeeIds) {
            if (employeeId != null) {
                affected.add(employeeId);
            }
        }
        if (task.getAssigneeId() != null) {
            affected.add(task.getAssigneeId());
        }
        if (!affected.isEmpty()) {
            events.publishEvent(new Events.TaskChanged(task.getOrganizationId(), affected));
        }
    }

    private TaskDto toDto(Task task) {
        List<TaskDto> dtos = mapper.toTaskDtos(task.getOrganizationId(), List.of(task));
        return dtos.get(0);
    }

    private boolean touchesManagerOnlyFields(UpdateCommand command) {
        return command.title() != null
                || command.assigneeId() != null
                || command.priority() != null
                || command.estimateHours() != null
                || command.plannedStart() != null
                || command.dueDate() != null;
    }

    private void requireEmployee(UUID organizationId, UUID employeeId) {
        if (orgFacade.findEmployee(organizationId, employeeId).isEmpty()) {
            throw ApiException.validation("assigneeId", "Исполнитель не найден в организации");
        }
    }

    private String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw ApiException.validation("title", "Укажите название задачи");
        }
        String trimmed = title.trim();
        if (trimmed.length() > 300) {
            throw ApiException.validation("title", "Название задачи длиннее 300 символов");
        }
        return trimmed;
    }

    private BigDecimal normalizeEstimate(BigDecimal estimateHours) {
        if (estimateHours == null) {
            return null;
        }
        BigDecimal value = estimateHours.setScale(1, RoundingMode.HALF_UP);
        if (value.compareTo(MIN_ESTIMATE) < 0 || value.compareTo(MAX_ESTIMATE) > 0) {
            throw ApiException.validation("estimateHours", "Оценка трудозатрат — от 0,5 до 200 часов");
        }
        return value;
    }

    private void validateDates(LocalDate plannedStart, LocalDate dueDate) {
        if (plannedStart != null && dueDate != null && dueDate.isBefore(plannedStart)) {
            throw ApiException.validation("dueDate", "Срок раньше плановой даты начала");
        }
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        return value.toString();
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= 200 ? value : value.substring(0, 200);
    }

    private static String normalizeQuery(String query) {
        return query == null ? "" : query.trim();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
