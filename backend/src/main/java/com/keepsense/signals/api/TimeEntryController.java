package com.keepsense.signals.api;

import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import com.keepsense.signals.domain.TimeEntrySource;
import com.keepsense.signals.service.TimeEntryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Учёт часов (FR-SIG-1, FR-SIG-2, раздел 8.4). Область видимости проверяется в сервисе. */
@RestController
@RequestMapping("/api/v1/time-entries")
@PreAuthorize("hasAuthority('timeentry.write')")
public class TimeEntryController {

    private final TimeEntryService timeEntryService;

    public TimeEntryController(TimeEntryService timeEntryService) {
        this.timeEntryService = timeEntryService;
    }

    public record CreateTimeEntryRequest(
            UUID employeeId,
            @NotNull LocalDate date,
            @NotNull BigDecimal hours,
            UUID taskId,
            TimeEntrySource source) {}

    public record UpdateTimeEntryRequest(BigDecimal hours, UUID taskId, TimeEntrySource source) {}

    @GetMapping
    public PageResponse<TimeEntryDto> list(
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "from", required = false) LocalDate from,
            @RequestParam(name = "to", required = false) LocalDate to,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        return timeEntryService.list(
                employeeId,
                from,
                to,
                PageQuery.of(page, size, sort, Sort.by(Sort.Direction.DESC, "date")));
    }

    @PostMapping
    public ResponseEntity<TimeEntryDto> create(@Valid @RequestBody CreateTimeEntryRequest request) {
        TimeEntryDto created = timeEntryService.create(new TimeEntryService.CreateCommand(
                request.employeeId(), request.date(), request.hours(), request.taskId(), request.source()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public TimeEntryDto update(@PathVariable UUID id, @RequestBody UpdateTimeEntryRequest request) {
        return timeEntryService.update(
                id, new TimeEntryService.UpdateCommand(request.hours(), request.taskId(), request.source()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        timeEntryService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
