package com.keepsense.projects.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.projects.api.ProjectDto;
import com.keepsense.projects.api.TaskDto;
import com.keepsense.projects.api.TaskEventDto;
import com.keepsense.projects.domain.Project;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskEvent;
import com.keepsense.projects.repo.ProjectRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Маппинг сущностей проектов и задач в DTO. Сущности из API не возвращаются (правило 5). */
@Component
public class ProjectMapper {

    private final OrgFacade orgFacade;
    private final ProjectRepository projectRepository;

    public ProjectMapper(OrgFacade orgFacade, ProjectRepository projectRepository) {
        this.orgFacade = orgFacade;
        this.projectRepository = projectRepository;
    }

    public Map<UUID, String> employeeNames(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, employeeIds)) {
            names.put(employee.id(), employee.fullName());
        }
        return names;
    }

    /** «Сегодня» в часовом поясе организации — от него считается просрочка. */
    public LocalDate today(UUID organizationId) {
        return LocalDate.now(ZoneId.of(orgFacade.organization(organizationId).timezone()));
    }

    public ProjectDto toProjectDto(Project project, Map<UUID, String> names, int totalTasks, int openTasks) {
        List<ProjectDto.MemberDto> members = project.getMemberIds().stream()
                .sorted(Comparator.comparing(id -> names.getOrDefault(id, "")))
                .map(id -> new ProjectDto.MemberDto(id, names.getOrDefault(id, "")))
                .toList();
        return new ProjectDto(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getOwnerId(),
                project.getOwnerId() == null ? null : names.get(project.getOwnerId()),
                project.getPlannedStart(),
                project.getPlannedEnd(),
                project.getStatus().name(),
                members,
                totalTasks,
                openTasks,
                project.getCreatedAt(),
                project.getUpdatedAt(),
                project.getVersion() == null ? 0L : project.getVersion());
    }

    public List<TaskDto> toTaskDtos(UUID organizationId, List<Task> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return List.of();
        }
        Set<UUID> assignees = new LinkedHashSet<>();
        Set<UUID> projectIds = new LinkedHashSet<>();
        for (Task task : tasks) {
            if (task.getAssigneeId() != null) {
                assignees.add(task.getAssigneeId());
            }
            projectIds.add(task.getProjectId());
        }
        Map<UUID, String> names = employeeNames(organizationId, assignees);
        Map<UUID, String> projectNames = new HashMap<>();
        for (Project project : projectRepository.findAllById(projectIds)) {
            projectNames.put(project.getId(), project.getName());
        }
        LocalDate today = today(organizationId);
        return tasks.stream().map(task -> toTaskDto(task, names, projectNames, today)).toList();
    }

    public TaskDto toTaskDto(Task task, Map<UUID, String> names, Map<UUID, String> projectNames, LocalDate today) {
        return new TaskDto(
                task.getId(),
                task.getProjectId(),
                projectNames.get(task.getProjectId()),
                task.getTitle(),
                task.getDescription(),
                task.getAssigneeId(),
                task.getAssigneeId() == null ? null : names.get(task.getAssigneeId()),
                task.getPriority().name(),
                task.getEstimateHours() == null ? null : task.getEstimateHours().doubleValue(),
                task.getPlannedStart(),
                task.getDueDate(),
                task.getStatus().name(),
                task.getReopenCount(),
                task.getCompletedAt(),
                task.getArchivedAt(),
                task.isOverdue(today),
                task.getCreatedAt(),
                task.getUpdatedAt(),
                task.getVersion() == null ? 0L : task.getVersion());
    }

    public TaskEventDto toEventDto(TaskEvent event, Map<UUID, String> names) {
        return new TaskEventDto(
                event.getId(),
                event.getType().name(),
                event.getFromValue(),
                event.getToValue(),
                event.getActorId(),
                event.getActorId() == null ? null : names.get(event.getActorId()),
                event.getAt());
    }
}
