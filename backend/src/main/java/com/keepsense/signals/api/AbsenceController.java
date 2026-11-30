package com.keepsense.signals.api;

import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import com.keepsense.signals.domain.AbsenceType;
import com.keepsense.signals.service.AbsenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Отсутствия (FR-SIG-3, раздел 8.4). Без причин и диагнозов. */
@RestController
@RequestMapping("/api/v1/absences")
@PreAuthorize("hasAuthority('absence.write')")
public class AbsenceController {

    private final AbsenceService absenceService;

    public AbsenceController(AbsenceService absenceService) {
        this.absenceService = absenceService;
    }

    public record CreateAbsenceRequest(
            UUID employeeId,
            @NotNull LocalDate dateFrom,
            @NotNull LocalDate dateTo,
            @NotNull AbsenceType type) {}

    @GetMapping
    public PageResponse<AbsenceDto> list(
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "from", required = false) LocalDate from,
            @RequestParam(name = "to", required = false) LocalDate to,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        return absenceService.list(
                employeeId,
                from,
                to,
                PageQuery.of(page, size, sort, Sort.by(Sort.Direction.DESC, "dateFrom")));
    }

    @PostMapping
    public ResponseEntity<AbsenceDto> create(@Valid @RequestBody CreateAbsenceRequest request) {
        AbsenceDto created = absenceService.create(new AbsenceService.CreateCommand(
                request.employeeId(), request.dateFrom(), request.dateTo(), request.type()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        absenceService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
