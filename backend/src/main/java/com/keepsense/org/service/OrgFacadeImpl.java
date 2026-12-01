package com.keepsense.org.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.Department;
import com.keepsense.org.domain.Employee;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.org.domain.Holiday;
import com.keepsense.org.domain.Organization;
import com.keepsense.org.repo.DepartmentRepository;
import com.keepsense.org.repo.EmployeeRepository;
import com.keepsense.org.repo.HolidayRepository;
import com.keepsense.org.repo.OrganizationRepository;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link OrgFacade}: организация, сотрудники, оргструктура, рабочий календарь. */
@Service
@Transactional
public class OrgFacadeImpl implements OrgFacade {

    private final OrganizationRepository organizationRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final HolidayRepository holidayRepository;
    private final AuditFacade auditFacade;
    private final ApplicationEventPublisher events;

    public OrgFacadeImpl(
            OrganizationRepository organizationRepository,
            EmployeeRepository employeeRepository,
            DepartmentRepository departmentRepository,
            HolidayRepository holidayRepository,
            AuditFacade auditFacade,
            ApplicationEventPublisher events) {
        this.organizationRepository = organizationRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.holidayRepository = holidayRepository;
        this.auditFacade = auditFacade;
        this.events = events;
    }

    @Override
    public UUID bootstrapOrganization(BootstrapCommand command) {
        if (organizationRepository.count() > 0) {
            throw new ApiException(ApiErrorCode.SETUP_ALREADY_DONE, "Организация уже создана");
        }
        Organization organization = new Organization();
        organization.setName(command.organizationName());
        organization.setCurrency(command.currency() == null ? "KGS" : command.currency().toUpperCase());
        organization.setTimezone(command.timezone() == null ? "Asia/Bishkek" : command.timezone());
        // organization — корневая сущность: organization_id ссылается на себя (решение 16.1)
        organization.setId(UUID.randomUUID());
        organization.setOrganizationId(organization.getId());
        Organization saved = organizationRepository.save(organization);

        Employee owner = new Employee();
        owner.setOrganizationId(saved.getId());
        owner.setFullName(command.ownerFullName());
        owner.setEmail(command.ownerEmail());
        owner.setGrade(Grade.LEAD);
        owner.setStatus(EmployeeStatus.ACTIVE);
        owner.setHireDate(LocalDate.now());
        employeeRepository.save(owner);

        auditFacade.record(
                saved.getId(), null, AuditEventType.EMPLOYEE_CREATED, "organization", saved.getId().toString(),
                Map.of("bootstrap", true, "ownerEmail", command.ownerEmail() == null ? "" : command.ownerEmail()));
        events.publishEvent(new Events.EmployeeChanged(saved.getId(), Set.of(owner.getId())));
        return saved.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrgInfo> findOrganization() {
        return organizationRepository.findFirstByOrderByCreatedAtAsc().map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public OrgInfo organization(UUID organizationId) {
        return toInfo(requireOrganization(organizationId));
    }

    @Override
    public void updateOrganization(
            UUID organizationId,
            String name,
            String currency,
            String timezone,
            short workDaysMask,
            BigDecimal workHoursPerDay) {
        Organization organization = requireOrganization(organizationId);
        organization.setName(name);
        organization.setCurrency(currency.toUpperCase());
        organization.setTimezone(timezone);
        organization.setWorkDaysMask(workDaysMask);
        organization.setWorkHoursPerDay(workHoursPerDay);
        organizationRepository.save(organization);
    }

    private OrgInfo toInfo(Organization organization) {
        return new OrgInfo(
                organization.getId(),
                organization.getName(),
                organization.getCurrency(),
                organization.getTimezone(),
                organization.getWorkDaysMask(),
                organization.getWorkHoursPerDay(),
                organization.getCreatedAt());
    }

    private Organization requireOrganization(UUID organizationId) {
        return organizationRepository
                .findById(organizationId)
                .orElseThrow(() -> ApiException.notFound("Организация не найдена"));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EmployeeInfo> findEmployee(UUID organizationId, UUID employeeId) {
        return employeeRepository.findByIdAndOrganizationId(employeeId, organizationId).map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public EmployeeInfo requireEmployee(UUID organizationId, UUID employeeId) {
        return findEmployee(organizationId, employeeId)
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EmployeeInfo> findEmployeeByEmail(UUID organizationId, String email) {
        return employeeRepository
                .findByOrganizationIdAndEmailIgnoreCase(organizationId, email == null ? "" : email.trim())
                .map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmployeeInfo> activeEmployees(UUID organizationId) {
        return employeeRepository
                .findByOrganizationIdAndStatusIn(
                        organizationId, List.of(EmployeeStatus.ACTIVE, EmployeeStatus.ON_LEAVE))
                .stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmployeeInfo> allEmployees(UUID organizationId) {
        return employeeRepository.findByOrganizationId(organizationId).stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    public List<EmployeeInfo> employeesByIds(UUID organizationId, Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return employeeRepository.findByOrganizationIdAndIdIn(organizationId, ids).stream()
                .map(this::toInfo)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> activeEmployeeIds(UUID organizationId) {
        return employeeRepository
                .findByOrganizationIdAndStatusIn(
                        organizationId, List.of(EmployeeStatus.ACTIVE, EmployeeStatus.ON_LEAVE))
                .stream()
                .map(Employee::getId)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> subordinateIds(UUID organizationId, UUID managerEmployeeId) {
        List<Employee> all = employeeRepository.findByOrganizationId(organizationId);
        Map<UUID, List<UUID>> children = new HashMap<>();
        for (Employee employee : all) {
            if (employee.getManagerId() != null) {
                children.computeIfAbsent(employee.getManagerId(), key -> new ArrayList<>()).add(employee.getId());
            }
        }
        Set<UUID> result = new HashSet<>();
        Deque<UUID> queue = new ArrayDeque<>(children.getOrDefault(managerEmployeeId, List.of()));
        while (!queue.isEmpty()) {
            UUID current = queue.poll();
            if (!result.add(current) || current.equals(managerEmployeeId)) {
                continue; // защита от циклов и повторного обхода
            }
            queue.addAll(children.getOrDefault(current, List.of()));
        }
        result.remove(managerEmployeeId);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> directSubordinateIds(UUID organizationId, UUID managerEmployeeId) {
        return employeeRepository.findByManagerId(managerEmployeeId).stream()
                .filter(e -> e.getOrganizationId().equals(organizationId))
                .map(Employee::getId)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasSubordinates(UUID organizationId, UUID managerEmployeeId) {
        return !directSubordinateIds(organizationId, managerEmployeeId).isEmpty();
    }

    @Override
    public EmployeeInfo createEmployee(UUID organizationId, CreateEmployeeCommand command) {
        Employee employee = new Employee();
        employee.setOrganizationId(organizationId);
        employee.setFullName(command.fullName());
        employee.setEmail(normalizeEmail(command.email()));
        employee.setDepartmentId(command.departmentId());
        employee.setPosition(command.position());
        employee.setGrade(command.grade() == null ? Grade.MIDDLE : command.grade());
        employee.setManagerId(resolveManagerForCreate(organizationId, command.managerId()));
        employee.setHireDate(command.hireDate() == null ? LocalDate.now() : command.hireDate());
        employee.setSalary(command.salary());
        employee.setExternalId(blankToNull(command.externalId()));
        employee.setStatus(EmployeeStatus.ACTIVE);
        Employee saved = employeeRepository.save(employee);
        auditFacade.record(
                organizationId, null, AuditEventType.EMPLOYEE_CREATED, "employee", saved.getId().toString(),
                Map.of("fullName", saved.getFullName()));
        events.publishEvent(new Events.EmployeeChanged(organizationId, Set.of(saved.getId())));
        return toInfo(saved);
    }

    @Override
    public EmployeeInfo updateEmployee(UUID organizationId, UUID employeeId, UpdateEmployeeCommand command) {
        Employee employee = requireEmployeeEntity(organizationId, employeeId);
        if (command.managerId() != null && !command.managerId().equals(employee.getManagerId())) {
            changeManager(organizationId, employeeId, command.managerId());
        }
        if (command.fullName() != null) {
            employee.setFullName(command.fullName());
        }
        if (command.email() != null) {
            employee.setEmail(normalizeEmail(command.email()));
        }
        if (command.departmentId() != null) {
            employee.setDepartmentId(command.departmentId());
        }
        if (command.position() != null) {
            employee.setPosition(command.position());
        }
        if (command.grade() != null) {
            employee.setGrade(command.grade());
        }
        if (command.hireDate() != null) {
            employee.setHireDate(command.hireDate());
        }
        if (command.salary() != null) {
            employee.setSalary(command.salary());
        }
        if (command.status() != null) {
            employee.setStatus(command.status());
        }
        if (command.externalId() != null) {
            employee.setExternalId(blankToNull(command.externalId()));
        }
        Employee saved = employeeRepository.save(employee);
        auditFacade.record(
                organizationId, null, AuditEventType.EMPLOYEE_UPDATED, "employee", employeeId.toString(), Map.of());
        events.publishEvent(new Events.EmployeeChanged(organizationId, Set.of(employeeId)));
        return toInfo(saved);
    }

    @Override
    public void changeManager(UUID organizationId, UUID employeeId, UUID managerId) {
        Employee employee = requireEmployeeEntity(organizationId, employeeId);
        if (managerId != null) {
            if (managerId.equals(employeeId)) {
                throw new ApiException(ApiErrorCode.ORG_CYCLE, "Сотрудник не может быть руководителем сам себе");
            }
            requireEmployeeEntity(organizationId, managerId);
            for (UUID subordinate : subordinateIds(organizationId, employeeId)) {
                if (subordinate.equals(managerId)) {
                    throw new ApiException(
                            ApiErrorCode.ORG_CYCLE, "Нельзя назначить руководителем своего подчинённого: образуется цикл");
                }
            }
        }
        employee.setManagerId(managerId);
        employeeRepository.save(employee);
        auditFacade.record(
                organizationId,
                null,
                AuditEventType.EMPLOYEE_MANAGER_CHANGED,
                "employee",
                employeeId.toString(),
                Map.of("managerId", managerId == null ? "" : managerId.toString()));
        events.publishEvent(new Events.EmployeeChanged(organizationId, Set.of(employeeId)));
    }

    @Override
    public void markLeft(UUID organizationId, UUID employeeId, LocalDate leftAt) {
        Employee employee = requireEmployeeEntity(organizationId, employeeId);
        employee.setStatus(EmployeeStatus.LEFT);
        employee.setLeftAt(leftAt == null ? LocalDate.now() : leftAt);
        employeeRepository.save(employee);
        events.publishEvent(new Events.EmployeeChanged(organizationId, Set.of(employeeId)));
    }

    private UUID resolveManagerForCreate(UUID organizationId, UUID managerId) {
        if (managerId == null) {
            return null;
        }
        requireEmployeeEntity(organizationId, managerId);
        return managerId;
    }

    private Employee requireEmployeeEntity(UUID organizationId, UUID employeeId) {
        return employeeRepository
                .findByIdAndOrganizationId(employeeId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
    }

    private EmployeeInfo toInfo(Employee employee) {
        return new EmployeeInfo(
                employee.getId(),
                employee.getOrganizationId(),
                employee.getFullName(),
                employee.getEmail(),
                employee.getDepartmentId(),
                employee.getPosition(),
                employee.getGrade(),
                employee.getManagerId(),
                employee.getHireDate(),
                employee.getSalary(),
                employee.getStatus(),
                employee.getExternalId());
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal workHoursPerDay(UUID organizationId) {
        return requireOrganization(organizationId).getWorkHoursPerDay();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isWorkingDay(UUID organizationId, LocalDate date) {
        Organization organization = requireOrganization(organizationId);
        return isWorkingDay(organization, date);
    }

    private boolean isWorkingDay(Organization organization, LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        int bit = 1 << (day.getValue() - 1);
        if ((organization.getWorkDaysMask() & bit) == 0) {
            return false;
        }
        return !holidayRepository.existsByOrganizationIdAndDate(organization.getId(), date);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<LocalDate> holidays(UUID organizationId, LocalDate from, LocalDate to) {
        Set<LocalDate> result = new HashSet<>();
        for (Holiday holiday : holidayRepository.findByOrganizationIdAndDateBetween(organizationId, from, to)) {
            result.add(holiday.getDate());
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<HolidayInfo> holidayList(UUID organizationId, Integer year) {
        List<Holiday> holidays = holidayRepository.findByOrganizationIdOrderByDateAsc(organizationId);
        return holidays.stream()
                .filter(holiday -> year == null || holiday.getDate().getYear() == year)
                .map(this::toHolidayInfo)
                .toList();
    }

    @Override
    public HolidayInfo addHoliday(UUID organizationId, LocalDate date, String name) {
        if (date == null) {
            throw ApiException.validation("date", "Укажите дату праздника");
        }
        if (holidayRepository.existsByOrganizationIdAndDate(organizationId, date)) {
            throw ApiException.validation("date", "Этот день уже отмечен как праздничный");
        }
        Holiday holiday = new Holiday();
        holiday.setOrganizationId(organizationId);
        holiday.setDate(date);
        holiday.setName(blankToNull(name));
        return toHolidayInfo(holidayRepository.save(holiday));
    }

    @Override
    public void removeHoliday(UUID organizationId, UUID holidayId) {
        Holiday holiday = holidayRepository
                .findByIdAndOrganizationId(holidayId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Праздник не найден"));
        holidayRepository.delete(holiday);
    }

    private HolidayInfo toHolidayInfo(Holiday holiday) {
        return new HolidayInfo(holiday.getId(), holiday.getDate(), holiday.getName());
    }

    private static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim().toLowerCase();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    // ---------------------------------------------------------------------
    // Отделы и справочники используются контроллерами модуля
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<DepartmentInfo> departments(UUID organizationId) {
        return departmentRepository.findByOrganizationIdOrderByNameAsc(organizationId).stream()
                .map(d -> new DepartmentInfo(d.getId(), d.getName(), d.getParentId()))
                .toList();
    }

    public DepartmentInfo createDepartment(UUID organizationId, String name, UUID parentId) {
        if (parentId != null) {
            departmentRepository
                    .findByIdAndOrganizationId(parentId, organizationId)
                    .orElseThrow(() -> ApiException.notFound("Родительский отдел не найден"));
            int depth = departmentDepth(organizationId, parentId);
            if (depth >= 3) {
                throw ApiException.validation("parentId", "Допустимо не более трёх уровней подразделений");
            }
        }
        Department department = new Department();
        department.setOrganizationId(organizationId);
        department.setName(name);
        department.setParentId(parentId);
        return toDepartmentInfo(departmentRepository.save(department));
    }

    public DepartmentInfo updateDepartment(UUID organizationId, UUID departmentId, String name, UUID parentId) {
        Department department = departmentRepository
                .findByIdAndOrganizationId(departmentId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Отдел не найден"));
        if (name != null) {
            department.setName(name);
        }
        if (parentId != null && !parentId.equals(departmentId)) {
            department.setParentId(parentId);
        }
        return toDepartmentInfo(departmentRepository.save(department));
    }

    private int departmentDepth(UUID organizationId, UUID departmentId) {
        int depth = 0;
        UUID current = departmentId;
        Set<UUID> visited = new HashSet<>();
        while (current != null && visited.add(current)) {
            depth++;
            Optional<Department> department = departmentRepository.findByIdAndOrganizationId(current, organizationId);
            if (department.isEmpty()) {
                break;
            }
            current = department.get().getParentId();
        }
        return depth;
    }

    private DepartmentInfo toDepartmentInfo(Department department) {
        return new DepartmentInfo(department.getId(), department.getName(), department.getParentId());
    }
}
