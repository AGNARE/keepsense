package com.keepsense.projects.api;

import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.service.TaskService;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Задачи: создание, карточка с историей, правка, смена статуса, архивация, «мои задачи» (раздел 8.3).
 *
 * <p>Конкурентное изменение защищено версией: {@code version} в теле или {@code If-Match};
 * расхождение даёт 409 {@code CONFLICT_VERSION}.
 */
@RestController
@RequestMapping("/api/v1")
public class TaskController {

    private final TaskService taskService;

    public TaskController(TaskService taskService) {
        this.taskService = taskService;
    }

    public record CreateTaskRequest(
            @NotBlank String title,
            String description,
            UUID assigneeId,
            TaskPriority priority,
            BigDecimal estimateHours,
            LocalDate plannedStart,
            LocalDate dueDate,
            TaskStatus status) {}

    public record UpdateTaskRequest(
            String title,
            String description,
            UUID assigneeId,
            TaskPriority priority,
            BigDecimal estimateHours,
            LocalDate plannedStart,
            LocalDate dueDate,
            Long version) {}

    public record StatusRequest(@NotNull TaskStatus status, Long version) {}

    @PostMapping("/projects/{projectId}/tasks")
    @PreAuthorize("hasAuthority('task.write')")
    public ResponseEntity<TaskDto> create(
            @PathVariable UUID projectId, @Valid @RequestBody CreateTaskRequest request) {
        TaskDto created = taskService.create(
                projectId,
                new TaskService.CreateCommand(
                        request.title(),
                        request.description(),
                        request.assigneeId(),
                        request.priority(),
                        request.estimateHours(),
                        request.plannedStart(),
                        request.dueDate(),
                        request.status()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/tasks/{id}")
    @PreAuthorize("hasAuthority('task.read')")
    public TaskDto.Detail get(@PathVariable UUID id) {
        return taskService.get(id);
    }

    @PatchMapping("/tasks/{id}")
    @PreAuthorize("hasAuthority('task.write')")
    public TaskDto update(
            @PathVariable UUID id,
            @RequestBody UpdateTaskRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return taskService.update(
                id,
                new TaskService.UpdateCommand(
                        request.title(),
                        request.description(),
                        request.assigneeId(),
                        request.priority(),
                        request.estimateHours(),
                        request.plannedStart(),
                        request.dueDate()),
                resolveVersion(request.version(), ifMatch));
    }

    @PostMapping("/tasks/{id}/status")
    @PreAuthorize("hasAuthority('task.write')")
    public TaskDto changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody StatusRequest request,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return taskService.changeStatus(id, request.status(), resolveVersion(request.version(), ifMatch));
    }

    @PostMapping("/tasks/{id}/archive")
    @PreAuthorize("hasAuthority('task.write')")
    public TaskDto archive(@PathVariable UUID id) {
        return taskService.archive(id);
    }

    @GetMapping("/me/tasks")
    @PreAuthorize("hasAuthority('task.read')")
    public PageResponse<TaskDto> myTasks(
            @RequestParam(name = "status", required = false) TaskStatus status,
            @RequestParam(name = "projectId", required = false) UUID projectId,
            @RequestParam(name = "overdue", required = false) Boolean overdue,
            @RequestParam(name = "query", required = false) String query,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        return taskService.myTasks(
                status,
                projectId,
                overdue,
                query,
                PageQuery.of(
                        page,
                        size,
                        sort,
                        Sort.by(Sort.Direction.ASC, "dueDate").and(Sort.by(Sort.Direction.DESC, "createdAt"))));
    }

    /** Версия из тела или {@code If-Match: "3"} / {@code If-Match: W/"3"}. */
    private Long resolveVersion(Long bodyVersion, String ifMatch) {
        if (bodyVersion != null) {
            return bodyVersion;
        }
        if (ifMatch == null || ifMatch.isBlank() || "*".equals(ifMatch.trim())) {
            return null;
        }
        String normalized = ifMatch.trim();
        if (normalized.startsWith("W/")) {
            normalized = normalized.substring(2);
        }
        normalized = normalized.replace("\"", "").trim();
        try {
            return Long.parseLong(normalized);
        } catch (NumberFormatException e) {
            throw ApiException.validation("version", "Некорректная версия задачи");
        }
    }
}
