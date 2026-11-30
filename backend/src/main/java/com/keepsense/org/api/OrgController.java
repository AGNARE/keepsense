package com.keepsense.org.api;

import com.keepsense.org.OrgFacade;
import com.keepsense.shared.security.CurrentUserProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Профиль организации и подразделения (раздел 8.2). */
@RestController
@RequestMapping("/api/v1")
public class OrgController {

    private final OrgFacade orgFacade;
    private final CurrentUserProvider currentUserProvider;

    public OrgController(OrgFacade orgFacade, CurrentUserProvider currentUserProvider) {
        this.orgFacade = orgFacade;
        this.currentUserProvider = currentUserProvider;
    }

    public record OrgDto(String name, String currency, String timezone, short workDaysMask, BigDecimal workHoursPerDay) {}

    public record PatchOrgRequest(
            @NotBlank String name, @NotBlank String currency, @NotBlank String timezone,
            Short workDaysMask, BigDecimal workHoursPerDay) {}

    public record DepartmentDto(UUID id, String name, UUID parentId) {}

    public record DepartmentRequest(@NotBlank String name, UUID parentId) {}

    @GetMapping("/org")
    public OrgDto org() {
        OrgFacade.OrgInfo info = orgFacade.organization(currentUserProvider.requireOrganizationId());
        return new OrgDto(info.name(), info.currency(), info.timezone(), info.workDaysMask(), info.workHoursPerDay());
    }

    @PatchMapping("/org")
    @PreAuthorize("hasAuthority('org.settings.manage')")
    public OrgDto patch(@Valid @RequestBody PatchOrgRequest request) {
        UUID organizationId = currentUserProvider.requireOrganizationId();
        OrgFacade.OrgInfo current = orgFacade.organization(organizationId);
        orgFacade.updateOrganization(
                organizationId,
                request.name(),
                request.currency(),
                request.timezone(),
                request.workDaysMask() == null ? current.workDaysMask() : request.workDaysMask(),
                request.workHoursPerDay() == null ? current.workHoursPerDay() : request.workHoursPerDay());
        OrgFacade.OrgInfo updated = orgFacade.organization(organizationId);
        return new OrgDto(updated.name(), updated.currency(), updated.timezone(), updated.workDaysMask(), updated.workHoursPerDay());
    }

    @GetMapping("/departments")
    public List<DepartmentDto> departments() {
        return orgFacade.departments(currentUserProvider.requireOrganizationId()).stream()
                .map(d -> new DepartmentDto(d.id(), d.name(), d.parentId()))
                .toList();
    }

    @PostMapping("/departments")
    @PreAuthorize("hasAuthority('org.settings.manage')")
    public ResponseEntity<DepartmentDto> createDepartment(@Valid @RequestBody DepartmentRequest request) {
        var created = orgFacade.createDepartment(
                currentUserProvider.requireOrganizationId(), request.name(), request.parentId());
        return ResponseEntity.status(HttpStatus.CREATED).body(new DepartmentDto(created.id(), created.name(), created.parentId()));
    }

    @PatchMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('org.settings.manage')")
    public DepartmentDto updateDepartment(
            @org.springframework.web.bind.annotation.PathVariable UUID id, @Valid @RequestBody DepartmentRequest request) {
        var updated = orgFacade.updateDepartment(
                currentUserProvider.requireOrganizationId(), id, request.name(), request.parentId());
        return new DepartmentDto(updated.id(), updated.name(), updated.parentId());
    }

    @GetMapping("/departments/tree")
    public List<DepartmentDto> tree() {
        return departments();
    }
}
