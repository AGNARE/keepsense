package com.keepsense.actions.api;

import com.keepsense.actions.service.ExitService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Фиксация ухода сотрудника (FR-OUT-1, раздел 8.6). Доступ — только {@code exit.record} (HR). */
@RestController
@RequestMapping("/api/v1/employees")
public class ExitController {

    private final ExitService exitService;

    public ExitController(ExitService exitService) {
        this.exitService = exitService;
    }

    @PostMapping("/{id}/exit")
    @PreAuthorize("hasAuthority('exit.record')")
    public ExitResponse record(@PathVariable UUID id, @Valid @RequestBody ExitRequest request) {
        return exitService.record(id, request);
    }
}