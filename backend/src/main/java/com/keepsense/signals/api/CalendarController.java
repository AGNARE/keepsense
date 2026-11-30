package com.keepsense.signals.api;

import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.signals.service.CalendarService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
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

/** Рабочий календарь: праздники (FR-SIG-5, раздел 8.4). Управление — {@code org.settings.manage}. */
@RestController
@RequestMapping("/api/v1/calendar/holidays")
@PreAuthorize("hasAuthority('org.settings.manage')")
public class CalendarController {

    private final CalendarService calendarService;
    private final AccessPolicy accessPolicy;

    public CalendarController(CalendarService calendarService, AccessPolicy accessPolicy) {
        this.calendarService = calendarService;
        this.accessPolicy = accessPolicy;
    }

    public record CreateHolidayRequest(@NotNull LocalDate date, String name) {}

    @GetMapping
    public List<HolidayDto> list(@RequestParam(name = "year", required = false) Integer year) {
        return calendarService.holidays(accessPolicy.currentUser().organizationId(), year);
    }

    @PostMapping
    public ResponseEntity<HolidayDto> add(@Valid @RequestBody CreateHolidayRequest request) {
        HolidayDto created =
                calendarService.add(accessPolicy.currentUser().organizationId(), request.date(), request.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        calendarService.remove(accessPolicy.currentUser().organizationId(), id);
        return ResponseEntity.noContent().build();
    }
}
