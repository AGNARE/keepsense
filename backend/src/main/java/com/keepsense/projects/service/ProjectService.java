package com.keepsense.projects.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.projects.api.BoardDto;
import com.keepsense.projects.api.ProjectDto;
import com.keepsense.projects.api.TaskDto;
import com.keepsense.projects.api.TimelineDto;
import com.keepsense.projects.domain.Project;
import com.keepsense.projects.domain.ProjectStatus;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.repo.ProjectRepository;
import com.keepsense.projects.repo.TaskRepository;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.ProjectAccess;
import com.keepsense.shared.security.Role;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Проекты: портфель, карточка, доска, план-график, архивация (FR-PRJ-1…FR-PRJ-7).
 *
 * <p>Права: чтение — по scope {@code project.read} (ALL для OWNER/HR/MANAGER, SELF для EMPLOYEE);
 * управление — {@code project.manage} + {@link AccessPolicy#canAccessProject} (владелец или проект команды).
 */
@Service
@Transactional
public class ProjectService {

    private static final Comparator<Task> BOARD_ORDER = Comparator.comparingInt(
                    (Task task) -> task.getPriority().ordinal())
            .reversed()
            .thenComparing(Task::getDueDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Task::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final ProjectMapper mapper;

    public ProjectService(
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            ProjectMapper mapper) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.mapper = mapper;
    }

    public record CreateCommand(
            String name,
            String description,
            UUID ownerId,
            List<UUID> memberIds,
            LocalDate plannedStart,
            LocalDate plannedEnd) {}

    public record UpdateCommand(
            String name,
            String description,
            UUID ownerId,
            List<UUID> memberIds,
            LocalDate plannedStart,
            LocalDate plannedEnd) {}

    @Transactional(readOnly = true)
    public PageResponse<ProjectDto> list(
            ProjectStatus status, UUID ownerId, String query, PageQuery pageQuery) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        boolean applyVisibility = accessPolicy.scopeOf(Permission.PROJECT_READ) != Role.Scope.ALL;
        Collection<UUID> visible = applyVisibility
                ? accessPolicy.visibleEmployeeIds(Permission.PROJECT_READ)
                : List.of(user.employeeId());
        Page<Project> page = projectRepository.search(
                user.organizationId(),
                status,
                ownerId,
                normalizeQuery(query),
                applyVisibility,
                visible,
                pageQuery.toPageable());

        List<UUID> projectIds = page.getContent().stream().map(Project::getId).toList();
        Map<UUID, TaskRepository.ProjectTaskCount> counts = new LinkedHashMap<>();
        if (!projectIds.isEmpty()) {
            for (TaskRepository.ProjectTaskCount count :
                    taskRepository.countsByProjects(user.organizationId(), projectIds, TaskStatus.DONE)) {
                counts.put(count.getProjectId(), count);
            }
        }
        Set<UUID> employeeIds = new LinkedHashSet<>();
        for (Project project : page.getContent()) {
            if (project.getOwnerId() != null) {
                employeeIds.add(project.getOwnerId());
            }
            employeeIds.addAll(project.getMemberIds());
        }
        Map<UUID, String> names = mapper.employeeNames(user.organizationId(), employeeIds);
        return PageResponse.of(page, project -> {
            TaskRepository.ProjectTaskCount count = counts.get(project.getId());
            return mapper.toProjectDto(
                    project,
                    names,
                    count == null ? 0 : (int) count.getTotal(),
                    count == null ? 0 : (int) count.getOpen());
        });
    }

    @Transactional(readOnly = true)
    public ProjectDto get(UUID projectId) {
        Project project = requireProject(projectId);
        assertCanRead(project);
        return toProjectDto(project);
    }

    public ProjectDto create(CreateCommand command) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        String name = requireName(command.name());
        validateDates(command.plannedStart(), command.plannedEnd());
        UUID ownerId = command.ownerId() == null ? user.employeeId() : command.ownerId();
        requireEmployee(user.organizationId(), ownerId, "ownerId");

        Project project = new Project();
        project.setOrganizationId(user.organizationId());
        project.setName(name);
        project.setDescription(trimToNull(command.description()));
        project.setOwnerId(ownerId);
        project.setPlannedStart(command.plannedStart());
        project.setPlannedEnd(command.plannedEnd());
        project.setStatus(ProjectStatus.ACTIVE);
        project.getMemberIds().addAll(resolveMembers(user.organizationId(), command.memberIds()));
        Project saved = projectRepository.save(project);

        // MANAGER создаёт только «свои» проекты: владелец — он сам или сотрудник его команды (ТЗ 3.4).
        // Проверка после сохранения, потому что политика работает по идентификатору проекта.
        if (!accessPolicy.canAccessProject(saved.getId(), ProjectAccess.MANAGE)) {
            throw ApiException.accessDenied("Проект должен принадлежать вам или вашей команде");
        }
        return toProjectDto(saved);
    }

    public ProjectDto update(UUID projectId, UpdateCommand command) {
        Project project = requireProject(projectId);
        assertCanManage(project);
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();

        if (command.name() != null) {
            project.setName(requireName(command.name()));
        }
        if (command.description() != null) {
            project.setDescription(trimToNull(command.description()));
        }
        if (command.ownerId() != null) {
            requireEmployee(user.organizationId(), command.ownerId(), "ownerId");
            project.setOwnerId(command.ownerId());
        }
        if (command.plannedStart() != null) {
            project.setPlannedStart(command.plannedStart());
        }
        if (command.plannedEnd() != null) {
            project.setPlannedEnd(command.plannedEnd());
        }
        validateDates(project.getPlannedStart(), project.getPlannedEnd());
        if (command.memberIds() != null) {
            Set<UUID> members = resolveMembers(user.organizationId(), command.memberIds());
            project.getMemberIds().clear();
            project.getMemberIds().addAll(members);
        }
        Project saved = projectRepository.save(project);
        if (!accessPolicy.canAccessProject(saved.getId(), ProjectAccess.MANAGE)) {
            throw ApiException.accessDenied("Проект должен принадлежать вам или вашей команде");
        }
        return toProjectDto(saved);
    }

    /** FR-PRJ-1: архивация вместо удаления. Повторная архивация идемпотентна. */
    public ProjectDto archive(UUID projectId) {
        Project project = requireProject(projectId);
        assertCanManage(project);
        if (project.getStatus() != ProjectStatus.ARCHIVED) {
            project.setStatus(ProjectStatus.ARCHIVED);
            project = projectRepository.save(project);
        }
        return toProjectDto(project);
    }

    /** Доска проекта: колонки по статусам, фильтры и счётчики (FR-PRJ-5). */
    @Transactional(readOnly = true)
    public BoardDto board(UUID projectId, UUID assigneeId, TaskPriority priority, String query) {
        Project project = requireProject(projectId);
        assertCanRead(project);
        List<Task> tasks = new ArrayList<>(
                taskRepository.board(project.getOrganizationId(), projectId, assigneeId, priority, normalizeQuery(query)));
        tasks.sort(BOARD_ORDER);
        List<TaskDto> dtos = mapper.toTaskDtos(project.getOrganizationId(), tasks);
        Map<String, List<TaskDto>> byStatus = new LinkedHashMap<>();
        for (TaskStatus status : TaskStatus.values()) {
            byStatus.put(status.name(), new ArrayList<>());
        }
        for (TaskDto dto : dtos) {
            byStatus.get(dto.status()).add(dto);
        }
        List<BoardDto.Column> columns = byStatus.entrySet().stream()
                .map(entry -> new BoardDto.Column(entry.getKey(), entry.getValue().size(), entry.getValue()))
                .toList();
        ProjectDto projectDto = mapper.toProjectDto(
                project,
                memberNames(project),
                dtos.size(),
                (int) dtos.stream().filter(dto -> !TaskStatus.DONE.name().equals(dto.status())).count());
        return new BoardDto(projectDto, columns, dtos.size());
    }

    /** План-график: полосы по planned_start–due_date, группировка по исполнителю (FR-PRJ-6). */
    @Transactional(readOnly = true)
    public TimelineDto timeline(UUID projectId) {
        Project project = requireProject(projectId);
        assertCanRead(project);
        List<Task> tasks = new ArrayList<>(taskRepository.timeline(project.getOrganizationId(), projectId));
        tasks.sort(Comparator.comparing(Task::getPlannedStart, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Task::getDueDate, Comparator.nullsLast(Comparator.naturalOrder())));
        LocalDate today = mapper.today(project.getOrganizationId());
        Map<UUID, String> names = mapper.employeeNames(
                project.getOrganizationId(),
                tasks.stream().map(Task::getAssigneeId).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet()));

        Map<UUID, List<TimelineDto.Bar>> groups = new LinkedHashMap<>();
        for (Task task : tasks) {
            groups.computeIfAbsent(task.getAssigneeId(), key -> new ArrayList<>())
                    .add(new TimelineDto.Bar(
                            task.getId(),
                            task.getTitle(),
                            task.getStatus().name(),
                            task.getPriority().name(),
                            task.getPlannedStart(),
                            task.getDueDate(),
                            task.isOverdue(today)));
        }
        List<TimelineDto.Group> result = groups.entrySet().stream()
                .map(entry -> new TimelineDto.Group(
                        entry.getKey(),
                        entry.getKey() == null ? "Без исполнителя" : names.getOrDefault(entry.getKey(), ""),
                        entry.getValue()))
                .toList();
        LocalDate from = tasks.stream()
                .map(Task::getPlannedStart)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
        LocalDate to = tasks.stream()
                .map(Task::getDueDate)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
        return new TimelineDto(mapper.toProjectDto(project, memberNames(project), tasks.size(), 0), from, to, result);
    }

    // ------------------------------------------------------------------
    // Доступ
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public boolean canRead(UUID projectId) {
        if (!accessPolicy.has(Permission.PROJECT_READ)) {
            return false;
        }
        if (accessPolicy.scopeOf(Permission.PROJECT_READ) == Role.Scope.ALL) {
            return true;
        }
        return accessPolicy.canAccessProject(projectId, ProjectAccess.VIEW);
    }

    @Transactional(readOnly = true)
    public void assertCanRead(Project project) {
        if (!canRead(project.getId())) {
            throw ApiException.accessDenied("Нет доступа к этому проекту");
        }
    }

    public void assertCanManage(Project project) {
        assertCanManage(project.getId());
    }

    public void assertCanManage(UUID projectId) {
        if (!accessPolicy.has(Permission.PROJECT_MANAGE)) {
            throw ApiException.accessDenied("Недостаточно прав для управления проектами");
        }
        if (!accessPolicy.canAccessProject(projectId, ProjectAccess.MANAGE)) {
            throw ApiException.accessDenied("Проект не входит в вашу зону ответственности");
        }
    }

    @Transactional(readOnly = true)
    public Project requireProject(UUID projectId) {
        UUID organizationId = accessPolicy.currentUser().organizationId();
        return projectRepository
                .findByIdAndOrganizationId(projectId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Проект не найден"));
    }

    // ------------------------------------------------------------------
    // Внутреннее
    // ------------------------------------------------------------------

    private ProjectDto toProjectDto(Project project) {
        var counts = taskRepository.countsByProjects(
                project.getOrganizationId(), List.of(project.getId()), TaskStatus.DONE);
        int totalTasks = counts.isEmpty() ? 0 : (int) counts.get(0).getTotal();
        int openTasks = counts.isEmpty() ? 0 : (int) counts.get(0).getOpen();
        return mapper.toProjectDto(project, memberNames(project), totalTasks, openTasks);
    }

    private Map<UUID, String> memberNames(Project project) {
        Set<UUID> ids = new LinkedHashSet<>(project.getMemberIds());
        if (project.getOwnerId() != null) {
            ids.add(project.getOwnerId());
        }
        return mapper.employeeNames(project.getOrganizationId(), ids);
    }

    private Set<UUID> resolveMembers(UUID organizationId, List<UUID> memberIds) {
        if (memberIds == null || memberIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> unique = new LinkedHashSet<>(memberIds);
        unique.remove(null);
        List<OrgFacade.EmployeeInfo> found = orgFacade.employeesByIds(organizationId, unique);
        if (found.size() != unique.size()) {
            throw ApiException.validation("memberIds", "Участник не найден в организации");
        }
        return unique;
    }

    private void requireEmployee(UUID organizationId, UUID employeeId, String field) {
        if (employeeId == null || orgFacade.findEmployee(organizationId, employeeId).isEmpty()) {
            throw ApiException.validation(field, "Сотрудник не найден в организации");
        }
    }

    private String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw ApiException.validation("name", "Укажите название проекта");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 200) {
            throw ApiException.validation("name", "Название проекта длиннее 200 символов");
        }
        return trimmed;
    }

    private void validateDates(LocalDate plannedStart, LocalDate plannedEnd) {
        if (plannedStart != null && plannedEnd != null && plannedEnd.isBefore(plannedStart)) {
            throw ApiException.validation("plannedEnd", "Дата окончания раньше даты начала");
        }
    }

    private static String normalizeQuery(String query) {
        return query == null ? "" : query.trim();
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
