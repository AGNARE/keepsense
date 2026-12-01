package com.keepsense.org;

import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code org} (правило 2 раздела 6.3): другие модули работают только через него.
 */
public interface OrgFacade {

    record OrgInfo(
            UUID id,
            String name,
            String currency,
            String timezone,
            short workDaysMask,
            BigDecimal workHoursPerDay,
            java.time.Instant createdAt) {}

    record EmployeeInfo(
            UUID id,
            UUID organizationId,
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            EmployeeStatus status,
            String externalId) {}

    record DepartmentInfo(UUID id, String name, UUID parentId) {}

    /** Праздничный день календаря организации (FR-SIG-5). */
    record HolidayInfo(UUID id, LocalDate date, String name) {}

    record CreateEmployeeCommand(
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            String externalId) {}

    record UpdateEmployeeCommand(
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            EmployeeStatus status,
            String externalId) {}

    record BootstrapCommand(String organizationName, String currency, String timezone, String ownerFullName, String ownerEmail) {}

    record BootstrapResult(UUID organizationId, UUID employeeId) {}

    UUID bootstrapOrganization(BootstrapCommand command);

    Optional<OrgInfo> findOrganization();

    OrgInfo organization(UUID organizationId);

    void updateOrganization(UUID organizationId, String name, String currency, String timezone, short workDaysMask,
            BigDecimal workHoursPerDay);

    Optional<EmployeeInfo> findEmployee(UUID organizationId, UUID employeeId);

    EmployeeInfo requireEmployee(UUID organizationId, UUID employeeId);

    Optional<EmployeeInfo> findEmployeeByEmail(UUID organizationId, String email);

    List<EmployeeInfo> activeEmployees(UUID organizationId);

    /** Все сотрудники организации, включая ушедших: нужно для расчёта удержания в группах сравнения (5.10). */
    List<EmployeeInfo> allEmployees(UUID organizationId);

    List<EmployeeInfo> employeesByIds(UUID organizationId, Collection<UUID> ids);

    List<UUID> activeEmployeeIds(UUID organizationId);

    /** Все прямые и косвенные подчинённые, без самого руководителя (раздел 3.3, п. 2). */
    Set<UUID> subordinateIds(UUID organizationId, UUID managerEmployeeId);

    List<UUID> directSubordinateIds(UUID organizationId, UUID managerEmployeeId);

    boolean hasSubordinates(UUID organizationId, UUID managerEmployeeId);

    EmployeeInfo createEmployee(UUID organizationId, CreateEmployeeCommand command);

    EmployeeInfo updateEmployee(UUID organizationId, UUID employeeId, UpdateEmployeeCommand command);

    void changeManager(UUID organizationId, UUID employeeId, UUID managerId);

    void markLeft(UUID organizationId, UUID employeeId, LocalDate leftAt);

    BigDecimal workHoursPerDay(UUID organizationId);

    boolean isWorkingDay(UUID organizationId, LocalDate date);

    Set<LocalDate> holidays(UUID organizationId, LocalDate from, LocalDate to);

    /** Праздники организации; {@code year == null} — все, иначе только указанный год. */
    List<HolidayInfo> holidayList(UUID organizationId, Integer year);

    /** Добавить праздник. Повторная дата — ошибка валидации {@code VALIDATION_FAILED}. */
    HolidayInfo addHoliday(UUID organizationId, LocalDate date, String name);

    void removeHoliday(UUID organizationId, UUID holidayId);

    List<DepartmentInfo> departments(UUID organizationId);

    DepartmentInfo createDepartment(UUID organizationId, String name, UUID parentId);

    DepartmentInfo updateDepartment(UUID organizationId, UUID departmentId, String name, UUID parentId);
}
