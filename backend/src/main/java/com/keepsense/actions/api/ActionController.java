package com.keepsense.actions.api;

import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.service.ActionService;
import com.keepsense.shared.web.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Действия HR и премии (раздел 8.6 ТЗ). Логика — в {@link ActionService}. */
@RestController
@RequestMapping("/api/v1/actions")
public class ActionController {

    private final ActionService actionService;

    public ActionController(ActionService actionService) {
        this.actionService = actionService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('action.read')")
    public PageResponse<ActionDto> list(
            @RequestParam(name = "status", required = false) ActionStatus status,
            @RequestParam(name = "type", required = false) ActionType type,
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "responsibleId", required = false) UUID responsibleId,
            @RequestParam(name = "mine", required = false, defaultValue = "false") boolean mine,
            @RequestParam(name = "tab", required = false, defaultValue = "all") String tab,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        return actionService.list(tab, status, type, employeeId, responsibleId, mine, page, size, sort);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('action.read')")
    public ActionDetailDto get(@PathVariable UUID id) {
        return actionService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('action.propose')")
    public ResponseEntity<ActionDetailDto> create(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateActionRequest request) {
        ActionService.CreateResult result = actionService.create(request, idempotencyKey);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(result.detail());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('action.approve')")
    public ActionDetailDto approve(
            @PathVariable UUID id, @RequestBody(required = false) DecisionRequest request) {
        return actionService.approve(id, request == null ? null : request.comment());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('action.approve')")
    public ActionDetailDto reject(
            @PathVariable UUID id, @RequestBody(required = false) DecisionRequest request) {
        return actionService.reject(id, request == null ? null : request.comment());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('action.read')")
    public ActionDetailDto cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
        return actionService.cancel(id, request);
    }

    @PostMapping("/{id}/done")
    @PreAuthorize("hasAuthority('action.execute')")
    public ActionDetailDto done(@PathVariable UUID id, @Valid @RequestBody DoneRequest request) {
        return actionService.done(id, request);
    }
}