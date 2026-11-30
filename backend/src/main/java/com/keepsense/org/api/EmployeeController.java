package com.keepsense.org.api;

import com.keepsense.audit.AuditFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.Employee;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.org.repo.EmployeeRepository;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Сотрудники: список с фильтрами и карточка (UX-EM-1, UX-EM-2). */
@RestController
@RequestMapping("/api/v1/employees")
public class EmployeeController {

    private final EmployeeRepository employeeRepository;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final AuditFacade auditFacade;

    public EmployeeController(
            EmployeeRepository employeeRepository,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            AuditFacade auditFacade) {
        this.employeeRepository = employeeRepository;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.auditFacade = auditFacade;
    }

    public record EmployeeDto(
            UUID id,
            String fullName,
            String email,
            UUID departmentId,
            String departmentName,
            String position,
            String grade,
            UUID managerId,
            String managerName,
            LocalDate hireDate,
            BigDecimal salary,
            String status,
            long tenureMonths) {}

    public record PatchEmployeeRequest(
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            EmployeeStatus status) {}

    @GetMapping
    @PreAuthorize("hasAuthority('employee.read')")
    public PageResponse<EmployeeDto> list(
            @RequestParam(name = "query", required = false) String query,
            @RequestParam(name = "departmentId", required = false) UUID departmentId,
            @RequestParam(name = "grade", required = false) Grade grade,
            @RequestParam(name = "status", required = false) EmployeeStatus status,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {

        AuthPrincipal principal = currentUserProvider.require();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.EMPLOYEE_READ);
        boolean applyVisibility = accessPolicy.scopeOf(Permission.EMPLOYEE_READ) != com.keepsense.shared.security.Role.Scope.ALL;
        PageQuery pageQuery = PageQuery.of(page, size, sort, org.springframework.data.domain.Sort.by("fullName"));
        Page<Employee> result = employeeRepository.search(
                principal.organizationId(),
                query == null ? "" : query.trim(),
                departmentId,
                grade,
                status,
                applyVisibility,
                visible.isEmpty() ? List.of(principal.employeeId()) : visible,
                pageQuery.toPageable());
        return PageResponse.of(result, this::toDto);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('employee.read')")
    public EmployeeDto get(@PathVariable UUID id) {
        accessPolicy.assertCanAccessEmployee(id, Permission.EMPLOYEE_READ);
        AuthPrincipal principal = currentUserProvider.require();
        OrgFacade.EmployeeInfo employee = orgFacade.requireEmployee(principal.organizationId(), id);
        if (accessPolicy.has(Permission.SALARY_READ)) {
            auditFacade.recordSalaryView(principal.organizationId(), principal.userId(), id, "employee-card");
        }
        return toDto(employee);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('employee.write')")
    public EmployeeDto patch(@PathVariable UUID id, @RequestBody PatchEmployeeRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        accessPolicy.assertCanAccessEmployee(id, Permission.EMPLOYEE_WRITE);
        if (request.grade() != null && request.salary() != null) {
            throw ApiException.validation("salary", "Оклад меняется отдельно от грейда");
        }
        OrgFacade.EmployeeInfo updated = orgFacade.updateEmployee(
                principal.organizationId(),
                id,
                new OrgFacade.UpdateEmployeeCommand(
                        request.fullName(),
                        request.email(),
                        request.departmentId(),
                        request.position(),
                        request.grade(),
                        request.managerId(),
                        request.hireDate(),
                        request.salary(),
                        request.status(),
                        null));
        return toDto(updated);
    }

    private EmployeeDto toDto(Employee employee) {
        boolean salaryVisible = accessPolicy.has(Permission.SALARY_READ)
                || employee.getId().equals(currentUserProvider.requireEmployeeId());
        String managerName = employee.getManagerId() == null
                ? null
                : orgFacade
                        .findEmployee(employee.getOrganizationId(), employee.getManagerId())
                        .map(OrgFacade.EmployeeInfo::fullName)
                        .orElse(null);
        long tenureMonths = employee.getHireDate() == null
                ? 0
                : java.time.temporal.ChronoUnit.MONTHS.between(employee.getHireDate(), LocalDate.now());
        return new EmployeeDto(
                employee.getId(),
                employee.getFullName(),
                employee.getEmail(),
                employee.getDepartmentId(),
                null,
                employee.getPosition(),
                employee.getGrade().name(),
                employee.getManagerId(),
                managerName,
                employee.getHireDate(),
                salaryVisible ? employee.getSalary() : null,
                employee.getStatus().name(),
                tenureMonths);
    }

    private EmployeeDto toDto(OrgFacade.EmployeeInfo employee) {
        boolean salaryVisible = accessPolicy.has(Permission.SALARY_READ)
                || employee.id().equals(currentUserProvider.requireEmployeeId());
        String managerName = employee.managerId() == null
                ? null
                : orgFacade
                        .findEmployee(employee.organizationId(), employee.managerId())
                        .map(OrgFacade.EmployeeInfo::fullName)
                        .orElse(null);
        long tenureMonths = employee.hireDate() == null
                ? 0
                : java.time.temporal.ChronoUnit.MONTHS.between(employee.hireDate(), LocalDate.now());
        return new EmployeeDto(
                employee.id(),
                employee.fullName(),
                employee.email(),
                employee.departmentId(),
                null,
                employee.position(),
                employee.grade().name(),
                employee.managerId(),
                managerName,
                employee.hireDate(),
                salaryVisible ? employee.salary() : null,
                employee.status().name(),
                tenureMonths);
    }
}
