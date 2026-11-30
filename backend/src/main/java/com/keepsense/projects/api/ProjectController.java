package com.keepsense.projects.api;

import com.keepsense.projects.domain.ProjectStatus;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.service.ProjectService;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Проекты: портфель, карточка, доска, план-график, архивация (раздел 8.3, FR-PRJ-1…FR-PRJ-7). */
@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    public record CreateProjectRequest(
            @NotBlank String name,
            String description,
            UUID ownerId,
            List<UUID> memberIds,
            LocalDate plannedStart,
            LocalDate plannedEnd) {}

    public record UpdateProjectRequest(
            String name,
            String description,
            UUID ownerId,
            List<UUID> memberIds,
            LocalDate plannedStart,
            LocalDate plannedEnd) {}

    @GetMapping
    @PreAuthorize("hasAuthority('project.read')")
    public PageResponse<ProjectDto> list(
            @RequestParam(name = "status", required = false) ProjectStatus status,
            @RequestParam(name = "ownerId", required = false) UUID ownerId,
            @RequestParam(name = "query", required = false) String query,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        return projectService.list(
                status,
                ownerId,
                query,
                PageQuery.of(page, size, sort, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('project.read')")
    public ProjectDto get(@PathVariable UUID id) {
        return projectService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('project.manage')")
    public ResponseEntity<ProjectDto> create(@Valid @RequestBody CreateProjectRequest request) {
        ProjectDto created = projectService.create(new ProjectService.CreateCommand(
                request.name(),
                request.description(),
                request.ownerId(),
                request.memberIds(),
                request.plannedStart(),
                request.plannedEnd()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('project.manage')")
    public ProjectDto update(@PathVariable UUID id, @RequestBody UpdateProjectRequest request) {
        return projectService.update(
                id,
                new ProjectService.UpdateCommand(
                        request.name(),
                        request.description(),
                        request.ownerId(),
                        request.memberIds(),
                        request.plannedStart(),
                        request.plannedEnd()));
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAuthority('project.manage')")
    public ProjectDto archive(@PathVariable UUID id) {
        return projectService.archive(id);
    }

    @GetMapping("/{id}/board")
    @PreAuthorize("hasAuthority('project.read')")
    public BoardDto board(
            @PathVariable UUID id,
            @RequestParam(name = "assigneeId", required = false) UUID assigneeId,
            @RequestParam(name = "priority", required = false) TaskPriority priority,
            @RequestParam(name = "query", required = false) String query) {
        return projectService.board(id, assigneeId, priority, query);
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("hasAuthority('project.read')")
    public TimelineDto timeline(@PathVariable UUID id) {
        return projectService.timeline(id);
    }
}
