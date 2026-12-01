package com.keepsense.imports.service;

import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Состояние одного прогона импорта: снимок оргструктуры, кеши справочников и накопленные счётчики.
 *
 * <p>Снимок обновляется по ходу строк, поэтому сотрудник, созданный строкой 5, находится строкой 12 —
 * без повторных запросов в базу и без требования «руководитель выше подчинённого» в файле.
 * В пробном прогоне (dry-run) в снимок попадают заглушки с детерминированными идентификаторами:
 * так разбор последующих строк не отличается от применения, но в домен ничего не пишется.
 */
final class ImportContext {

    private final UUID organizationId;
    private final UUID actorUserId;
    private final boolean dryRun;
    private final boolean canReadSalary;
    private final LocalDate today;
    private final Set<String> seenKeys = new LinkedHashSet<>();
    private final Set<UUID> affectedEmployees = new LinkedHashSet<>();
    private final Set<String> plannedDepartments = new LinkedHashSet<>();
    private final Map<String, OrgFacade.EmployeeInfo> byExternalId = new LinkedHashMap<>();
    private final Map<String, OrgFacade.EmployeeInfo> byEmail = new LinkedHashMap<>();
    private final Map<String, UUID> departmentIds = new LinkedHashMap<>();
    private final Map<String, ProjectsFacade.ProjectInfo> projects = new LinkedHashMap<>();
    private final Map<String, ProjectsFacade.TaskInfo> tasks = new LinkedHashMap<>();
    private final Map<UUID, UUID> managerByEmployee = new LinkedHashMap<>();
    private final Map<UUID, OrgFacade.EmployeeInfo> byId = new LinkedHashMap<>();

    ImportContext(
            UUID organizationId,
            UUID actorUserId,
            boolean dryRun,
            boolean canReadSalary,
            LocalDate today,
            Iterable<OrgFacade.EmployeeInfo> employees) {
        this.organizationId = organizationId;
        this.actorUserId = actorUserId;
        this.dryRun = dryRun;
        this.canReadSalary = canReadSalary;
        this.today = today;
        for (OrgFacade.EmployeeInfo employee : employees) {
            remember(employee);
        }
    }

    UUID organizationId() {
        return organizationId;
    }

    UUID actorUserId() {
        return actorUserId;
    }

    boolean dryRun() {
        return dryRun;
    }

    boolean canReadSalary() {
        return canReadSalary;
    }

    LocalDate today() {
        return today;
    }

    Set<UUID> affectedEmployees() {
        return affectedEmployees;
    }

    Set<String> plannedDepartments() {
        return plannedDepartments;
    }

    Set<String> seenKeys() {
        return seenKeys;
    }

    /** Добавить сотрудника в снимок: после создания/обновления и при инициализации. */
    void remember(OrgFacade.EmployeeInfo employee) {
        byId.put(employee.id(), employee);
        if (employee.externalId() != null && !employee.externalId().isBlank()) {
            byExternalId.put(employee.externalId().trim(), employee);
        }
        if (employee.email() != null && !employee.email().isBlank()) {
            byEmail.put(employee.email().trim().toLowerCase(java.util.Locale.ROOT), employee);
        }
        managerByEmployee.put(employee.id(), employee.managerId());
    }

    Optional<OrgFacade.EmployeeInfo> byExternalId(String externalId) {
        return externalId == null ? Optional.empty() : Optional.ofNullable(byExternalId.get(externalId.trim()));
    }

    Optional<OrgFacade.EmployeeInfo> byEmail(String email) {
        return email == null
                ? Optional.empty()
                : Optional.ofNullable(byEmail.get(email.trim().toLowerCase(java.util.Locale.ROOT)));
    }

    /** Сотрудник по ссылке из CSV: поддерживаются и e-mail, и внешний идентификатор (FR-IMP-3). */
    Optional<OrgFacade.EmployeeInfo> byReference(String reference) {
        if (reference == null || reference.isBlank()) {
            return Optional.empty();
        }
        String value = reference.trim();
        Optional<OrgFacade.EmployeeInfo> byKey = byExternalId(value);
        if (byKey.isPresent()) {
            return byKey;
        }
        if (value.contains("@")) {
            return byEmail(value);
        }
        try {
            return Optional.ofNullable(byId.get(UUID.fromString(value)));
        } catch (IllegalArgumentException notUuid) {
            return Optional.empty();
        }
    }

    UUID managerOf(UUID employeeId) {
        return managerByEmployee.get(employeeId);
    }

    void managerOf(UUID employeeId, UUID managerId) {
        managerByEmployee.put(employeeId, managerId);
    }

    UUID departmentId(String normalizedName) {
        return departmentIds.get(normalizedName);
    }

    void departmentId(String normalizedName, UUID departmentId) {
        departmentIds.put(normalizedName, departmentId);
    }

    Optional<ProjectsFacade.ProjectInfo> project(String normalizedName) {
        return Optional.ofNullable(projects.get(normalizedName));
    }

    void project(String normalizedName, ProjectsFacade.ProjectInfo project) {
        projects.put(normalizedName, project);
    }

    Optional<ProjectsFacade.TaskInfo> task(String externalId) {
        return externalId == null ? Optional.empty() : Optional.ofNullable(tasks.get(externalId.trim()));
    }

    void task(String externalId, ProjectsFacade.TaskInfo task) {
        tasks.put(externalId.trim(), task);
    }

    /** Имя сущности для сообщений об ошибках. */
    static String title(ImportEntity entity) {
        return entity.titleRu();
    }
}
