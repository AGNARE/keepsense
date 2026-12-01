package com.keepsense.imports.service;

import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.signals.SignalsFacade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Применение одной строки CSV к домену (FR-IMP-3…6).
 *
 * <p>Каждая строка сначала валидируется целиком и только потом пишется: частично применённых строк не бывает.
 * Ошибка формата превращается в запись отчёта «строка, колонка, причина» и не останавливает остальные строки
 * (режим {@code failFast} обрабатывает {@link ImportRunner}).
 *
 * <p>Права проверяет {@link ImportService} один раз на файл; здесь их нет, потому что импорт идёт в фоновом
 * потоке без SecurityContext.
 */
@Component
public class ImportApplier {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ImportApplier.class);

    public enum Decision {
        CREATED,
        UPDATED,
        SKIPPED,
        ERROR
    }

    public record RowError(String column, String message) {}

    public record RowResult(int row, Decision decision, RowError error) {

        static RowResult created(int row) {
            return new RowResult(row, Decision.CREATED, null);
        }

        static RowResult updated(int row) {
            return new RowResult(row, Decision.UPDATED, null);
        }

        static RowResult skipped(int row) {
            return new RowResult(row, Decision.SKIPPED, null);
        }

        static RowResult failed(int row, RowError error) {
            return new RowResult(row, Decision.ERROR, error);
        }
    }

    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter RU = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final String EMAIL_PATTERN = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    private static final BigDecimal MAX_HOURS = new BigDecimal("24");
    private static final BigDecimal MIN_ESTIMATE = new BigDecimal("0.5");
    private static final BigDecimal MAX_ESTIMATE = new BigDecimal("200");
    private static final BigDecimal MAX_SALARY = new BigDecimal("1000000000");

    private final OrgFacade orgFacade;
    private final ProjectsFacade projectsFacade;
    private final SignalsFacade signalsFacade;
    private final com.keepsense.audit.AuditFacade auditFacade;

    public ImportApplier(
            OrgFacade orgFacade,
            ProjectsFacade projectsFacade,
            SignalsFacade signalsFacade,
            com.keepsense.audit.AuditFacade auditFacade) {
        this.orgFacade = orgFacade;
        this.projectsFacade = projectsFacade;
        this.signalsFacade = signalsFacade;
        this.auditFacade = auditFacade;
    }

    public RowResult apply(ImportEntity entity, ImportParser.ParsedRow row, ImportContext ctx) {
        try {
            return switch (entity) {
                case EMPLOYEES -> employee(row, ctx);
                case TASKS -> task(row, ctx);
                case TIME_ENTRIES -> timeEntry(row, ctx);
                case ABSENCES -> absence(row, ctx);
            };
        } catch (RowFailure failure) {
            return RowResult.failed(row.number(), new RowError(failure.column, failure.getMessage()));
        } catch (ApiException e) {
            return RowResult.failed(row.number(), new RowError(null, e.getMessage()));
        }
    }

    // ------------------------------------------------------------------ сотрудники

    private RowResult employee(ImportParser.ParsedRow row, ImportContext ctx) {
        String externalId = optional(row, "external_id", 120);
        String fullName = required(row, "full_name", 200);
        String email = optional(row, "email", 200);
        if (email != null) {
            email = email.toLowerCase(Locale.ROOT);
            if (!email.matches(EMAIL_PATTERN)) {
                fail("email", "Некорректный e-mail: " + email);
            }
        }
        if (externalId == null && email == null) {
            fail(
                    "external_id",
                    "Нужен «Внешний_ид» или «E-mail»: по этим ключам импорт обновляет сотрудника, а не создаёт дубль");
        }
        String key = externalId != null ? "employee|" + externalId : "employee|email|" + email;
        if (!ctx.seenKeys().add(key)) {
            fail(
                    "external_id",
                    "Ключ «" + (externalId == null ? email : externalId) + "» повторяется в файле");
        }

        Optional<OrgFacade.EmployeeInfo> byExternal =
                externalId == null ? Optional.empty() : ctx.byExternalId(externalId);
        Optional<OrgFacade.EmployeeInfo> byEmail = email == null ? Optional.empty() : ctx.byEmail(email);
        if (byExternal.isPresent() && byEmail.isPresent() && !byExternal.get().id().equals(byEmail.get().id())) {
            fail("email", "E-mail уже занят другим сотрудником: «" + byEmail.get().fullName() + "»");
        }
        OrgFacade.EmployeeInfo existing = byExternal.or(() -> byEmail).orElse(null);

        String position = optional(row, "position", 200);
        Grade grade = row.get("grade") == null ? null : grade(row.get("grade"));
        LocalDate hireDate = row.get("hire_date") == null ? null : date(row.get("hire_date"), "hire_date");
        BigDecimal salary = row.get("salary") == null ? null : decimal(row.get("salary"), "salary", BigDecimal.ZERO, MAX_SALARY);
        if (salary != null && !ctx.canReadSalary()) {
            fail("salary", "Импорт окладов доступен только HR: у вас нет права salary.read");
        }
        EmployeeStatus status = row.get("status") == null ? null : employeeStatus(row.get("status"));

        String departmentName = optional(row, "department", 200);
        UUID departmentId = null;
        if (departmentName != null) {
            departmentId = resolveDepartment(departmentName, ctx);
        } else if (existing != null) {
            departmentId = existing.departmentId();
        }

        UUID managerId = null;
        String managerRef = optional(row, "manager_external_id", 120);
        if (managerRef != null) {
            OrgFacade.EmployeeInfo manager = ctx.byReference(managerRef)
                    .orElseThrow(() -> new RowFailure(
                            "manager_external_id",
                            "Руководитель «" + managerRef
                                    + "» не найден: его строка должна быть в файле выше или уже загружена"));
            managerId = manager.id();
            if (existing != null) {
                assertNoCycle(existing.id(), managerId, ctx);
            }
        } else if (existing != null) {
            managerId = existing.managerId();
        }

        if (existing == null) {
            OrgFacade.EmployeeInfo created = ctx.dryRun()
                    ? placeholderEmployee(
                            ctx, fullName, email, departmentId, position, grade, managerId, hireDate, salary,
                            externalId, status)
                    : orgFacade.createEmployee(
                            ctx.organizationId(),
                            new OrgFacade.CreateEmployeeCommand(
                                    fullName,
                                    email,
                                    departmentId,
                                    position,
                                    grade,
                                    managerId,
                                    hireDate,
                                    salary,
                                    externalId));
            if (!ctx.dryRun() && status == EmployeeStatus.LEFT) {
                orgFacade.markLeft(ctx.organizationId(), created.id(), ctx.today());
            }
            auditSalary(ctx, created.id(), salary);
            ctx.remember(created);
            ctx.affectedEmployees().add(created.id());
            return RowResult.created(row.number());
        }

        String desiredPosition = position == null ? existing.position() : position;
        Grade desiredGrade = grade == null ? existing.grade() : grade;
        LocalDate desiredHireDate = hireDate == null ? existing.hireDate() : hireDate;
        BigDecimal desiredSalary = salary == null ? existing.salary() : salary.scale() > 2 ? salary.setScale(2, RoundingMode.HALF_UP) : salary;
        String desiredEmail = email == null ? existing.email() : email;
        String desiredExternalId = externalId == null ? existing.externalId() : externalId;
        EmployeeStatus desiredStatus = status == null ? existing.status() : status;

        boolean same = Objects.equals(existing.fullName(), fullName)
                && Objects.equals(existing.email(), desiredEmail)
                && Objects.equals(existing.departmentId(), departmentId)
                && Objects.equals(existing.position(), desiredPosition)
                && existing.grade() == desiredGrade
                && Objects.equals(existing.managerId(), managerId)
                && Objects.equals(existing.hireDate(), desiredHireDate)
                && sameAmount(existing.salary(), desiredSalary)
                && existing.status() == desiredStatus
                && Objects.equals(existing.externalId(), desiredExternalId);
        if (same) {
            ctx.affectedEmployees().add(existing.id());
            return RowResult.skipped(row.number());
        }
        if (!ctx.dryRun()) {
            OrgFacade.EmployeeInfo updated = orgFacade.updateEmployee(
                    ctx.organizationId(),
                    existing.id(),
                    new OrgFacade.UpdateEmployeeCommand(
                            fullName,
                            desiredEmail,
                            departmentId,
                            desiredPosition,
                            desiredGrade,
                            managerId,
                            desiredHireDate,
                            desiredSalary,
                            status == EmployeeStatus.LEFT ? null : desiredStatus,
                            desiredExternalId));
            if (status == EmployeeStatus.LEFT) {
                orgFacade.markLeft(ctx.organizationId(), existing.id(), ctx.today());
            }
            auditSalary(ctx, existing.id(), salary);
            ctx.remember(updated);
        } else {
            ctx.managerOf(existing.id(), managerId);
        }
        ctx.affectedEmployees().add(existing.id());
        return RowResult.updated(row.number());
    }

    private OrgFacade.EmployeeInfo placeholderEmployee(
            ImportContext ctx,
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            String externalId,
            EmployeeStatus status) {
        UUID id = UUID.nameUUIDFromBytes(("import|" + (externalId == null ? email : externalId)).getBytes());
        return new OrgFacade.EmployeeInfo(
                id,
                ctx.organizationId(),
                fullName,
                email,
                departmentId,
                position,
                grade == null ? Grade.MIDDLE : grade,
                managerId,
                hireDate,
                salary,
                status == null ? EmployeeStatus.ACTIVE : status,
                externalId);
    }

    /**
     * FR-IMP-6: импорт окладов — отдельное обращение к чувствительным данным, поэтому каждая применённая
     * строка с окладом пишется в аудит ({@code SALARY_VIEWED}). Пропущенные строки не пишутся: значения не
     * применялись.
     */
    private void auditSalary(ImportContext ctx, UUID employeeId, BigDecimal salary) {
        if (ctx.dryRun() || salary == null) {
            return;
        }
        try {
            auditFacade.recordSalaryView(ctx.organizationId(), ctx.actorUserId(), employeeId, "import");
        } catch (RuntimeException e) {
            LOG.warn("Не удалось записать аудит обращения к окладу {}: {}", employeeId, e.getMessage());
        }
    }

    private void assertNoCycle(UUID employeeId, UUID managerId, ImportContext ctx) {
        if (employeeId.equals(managerId)) {
            fail("manager_external_id", "Сотрудник не может быть руководителем сам себе");
        }
        UUID current = managerId;
        java.util.Set<UUID> visited = new java.util.HashSet<>();
        while (current != null && visited.add(current)) {
            if (current.equals(employeeId)) {
                fail(
                        "manager_external_id",
                        "Ссылка на руководителя образует цикл в оргструктуре (FR-IMP-6)");
            }
            current = ctx.managerOf(current);
        }
    }

    private UUID resolveDepartment(String name, ImportContext ctx) {        String normalized = ImportSchema.normalize(name);
        UUID known = ctx.departmentId(normalized);
        if (known != null) {
            return known;
        }
        if (ctx.dryRun()) {
            UUID planned = UUID.nameUUIDFromBytes(("department|" + normalized).getBytes());
            ctx.departmentId(normalized, planned);
            ctx.plannedDepartments().add(name.trim());
            return planned;
        }
        OrgFacade.DepartmentInfo created = orgFacade.createDepartment(ctx.organizationId(), name.trim(), null);
        ctx.departmentId(normalized, created.id());
        return created.id();
    }

    // ------------------------------------------------------------------ задачи

    private RowResult task(ImportParser.ParsedRow row, ImportContext ctx) {
        String externalId = required(row, "external_id", 120);
        String key = "task|" + externalId;
        if (!ctx.seenKeys().add(key)) {
            fail("external_id", "Ключ «" + externalId + "» повторяется в файле");
        }
        String projectName = required(row, "project", 200);
        ProjectsFacade.ProjectInfo project = ctx.project(ImportSchema.normalize(projectName))
                .or(() -> projectsFacade.findProjectByName(ctx.organizationId(), projectName))
                .orElseThrow(() -> new RowFailure(
                        "project",
                        "Проект «" + projectName + "» не найден: сначала создайте проект в интерфейсе"));
        ctx.project(ImportSchema.normalize(projectName), project);

        String title = required(row, "title", 300);
        String description = optional(row, "description", 4000);
        UUID assigneeId = null;
        String assigneeRef = optional(row, "assignee", 200);
        if (assigneeRef != null) {
            assigneeId = ctx.byReference(assigneeRef)
                    .map(OrgFacade.EmployeeInfo::id)
                    .orElseThrow(() -> new RowFailure(
                            "assignee", "Исполнитель «" + assigneeRef + "» не найден в организации"));
        }
        String priority = row.get("priority") == null ? null : priority(row.get("priority")).name();
        BigDecimal estimate = row.get("estimate_hours") == null
                ? null
                : decimal(row.get("estimate_hours"), "estimate_hours", MIN_ESTIMATE, MAX_ESTIMATE);
        LocalDate plannedStart = row.get("planned_start") == null
                ? null
                : date(row.get("planned_start"), "planned_start");
        LocalDate dueDate = row.get("due_date") == null ? null : date(row.get("due_date"), "due_date");
        if (plannedStart != null && dueDate != null && dueDate.isBefore(plannedStart)) {
            fail("due_date", "Срок раньше плановой даты начала");
        }
        String statusName = row.get("status") == null ? null : taskStatus(row.get("status")).name();

        ProjectsFacade.TaskInfo existing = ctx.task(externalId)
                .or(() -> projectsFacade.findTaskByExternalId(ctx.organizationId(), externalId))
                .orElse(null);
        ProjectsFacade.ImportedTask imported = new ProjectsFacade.ImportedTask(
                project.id(),
                title,
                description,
                assigneeId,
                priority,
                estimate,
                plannedStart,
                dueDate,
                statusName == null ? null : ProjectsFacade.TaskState.valueOf(statusName),
                null,
                externalId);
        if (existing == null) {
            ProjectsFacade.TaskInfo created = ctx.dryRun()
                    ? new ProjectsFacade.TaskInfo(
                            UUID.nameUUIDFromBytes(key.getBytes()),
                            project.id(),
                            title,
                            assigneeId,
                            statusName == null ? ProjectsFacade.TaskState.TODO : ProjectsFacade.TaskState.valueOf(statusName),
                            estimate,
                            plannedStart,
                            dueDate,
                            null,
                            0,
                            false)
                    : projectsFacade.createImportedTask(ctx.organizationId(), imported);
            ctx.task(externalId, created);
            if (assigneeId != null) {
                ctx.affectedEmployees().add(assigneeId);
            }
            return RowResult.created(row.number());
        }
        boolean same = Objects.equals(existing.title(), title)
                && Objects.equals(existing.assigneeId(), assigneeId)
                && Objects.equals(existing.plannedStart(), plannedStart)
                && Objects.equals(existing.dueDate(), dueDate)
                && sameAmount(existing.estimateHours(), estimate)
                && (statusName == null || existing.state().name().equals(statusName));
        if (same) {
            if (assigneeId != null) {
                ctx.affectedEmployees().add(assigneeId);
            }
            return RowResult.skipped(row.number());
        }
        if (!ctx.dryRun()) {
            ProjectsFacade.TaskInfo updated =
                    projectsFacade.updateImportedTask(ctx.organizationId(), existing.id(), imported);
            ctx.task(externalId, updated);
            if (updated.assigneeId() != null) {
                ctx.affectedEmployees().add(updated.assigneeId());
            }
        }
        return RowResult.updated(row.number());
    }

    // ------------------------------------------------------------------ часы

    private RowResult timeEntry(ImportParser.ParsedRow row, ImportContext ctx) {
        OrgFacade.EmployeeInfo employee = requireEmployee(row, "employee", ctx);
        LocalDate date = date(required(row, "date", 20), "date");
        if (date.isAfter(ctx.today())) {
            fail("date", "Нельзя внести часы на будущую дату");
        }
        BigDecimal hours = decimal(required(row, "hours", 20), "hours", BigDecimal.ZERO, MAX_HOURS);
        String taskRef = optional(row, "task", 120);
        UUID taskId = null;
        if (taskRef != null) {
            ProjectsFacade.TaskInfo task = ctx.task(taskRef)
                    .or(() -> projectsFacade.findTaskByExternalId(ctx.organizationId(), taskRef))
                    .or(() -> asUuid(taskRef).flatMap(id -> projectsFacade.findTask(ctx.organizationId(), id)))
                    .orElseThrow(() -> new RowFailure("task", "Задача «" + taskRef + "» не найдена"));
            ctx.task(taskRef, task);
            taskId = task.id();
        }
        String source = row.get("source") == null ? "IMPORT" : timeEntrySource(row.get("source")).name();
        String externalId = optional(row, "external_id", 120);
        if (externalId != null && !ctx.seenKeys().add("time_entry|" + externalId)) {
            fail("external_id", "Ключ «" + externalId + "» повторяется в файле");
        }
        SignalsFacade.ImportedTimeEntry entry = new SignalsFacade.ImportedTimeEntry(
                employee.id(), date, hours, taskId, source, externalId);
        Optional<SignalsFacade.ImportedTimeEntryView> existing =
                signalsFacade.findImportedTimeEntry(ctx.organizationId(), externalId, employee.id(), date, taskId);
        if (existing.isEmpty()) {
            if (!ctx.dryRun()) {
                signalsFacade.saveImportedTimeEntry(ctx.organizationId(), null, entry);
            }
            ctx.affectedEmployees().add(employee.id());
            return RowResult.created(row.number());
        }
        SignalsFacade.ImportedTimeEntryView current = existing.get();
        boolean same = sameAmount(current.hours(), hours)
                && Objects.equals(current.taskId(), taskId)
                && Objects.equals(current.source(), source)
                && Objects.equals(current.externalId(), externalId);
        if (same) {
            ctx.affectedEmployees().add(employee.id());
            return RowResult.skipped(row.number());
        }
        if (!ctx.dryRun()) {
            signalsFacade.saveImportedTimeEntry(ctx.organizationId(), current.id(), entry);
        }
        ctx.affectedEmployees().add(employee.id());
        return RowResult.updated(row.number());
    }

    // ------------------------------------------------------------------ отсутствия

    private RowResult absence(ImportParser.ParsedRow row, ImportContext ctx) {
        OrgFacade.EmployeeInfo employee = requireEmployee(row, "employee", ctx);
        LocalDate dateFrom = date(required(row, "date_from", 20), "date_from");
        LocalDate dateTo = date(required(row, "date_to", 20), "date_to");
        if (dateTo.isBefore(dateFrom)) {
            fail("date_to", "Дата окончания раньше даты начала");
        }
        String type = absenceType(required(row, "type", 20)).name();
        String externalId = optional(row, "external_id", 120);
        if (externalId != null && !ctx.seenKeys().add("absence|" + externalId)) {
            fail("external_id", "Ключ «" + externalId + "» повторяется в файле");
        }
        SignalsFacade.ImportedAbsence absence =
                new SignalsFacade.ImportedAbsence(employee.id(), dateFrom, dateTo, type, externalId);
        Optional<SignalsFacade.ImportedAbsenceView> existing =
                signalsFacade.findImportedAbsence(
                        ctx.organizationId(), externalId, employee.id(), dateFrom, dateTo, type);
        if (existing.isEmpty()) {
            if (!ctx.dryRun()) {
                signalsFacade.saveImportedAbsence(ctx.organizationId(), null, absence);
            }
            ctx.affectedEmployees().add(employee.id());
            return RowResult.created(row.number());
        }
        SignalsFacade.ImportedAbsenceView current = existing.get();
        boolean same = current.dateFrom().equals(dateFrom)
                && current.dateTo().equals(dateTo)
                && Objects.equals(current.type(), type)
                && Objects.equals(current.externalId(), externalId);
        if (same) {
            ctx.affectedEmployees().add(employee.id());
            return RowResult.skipped(row.number());
        }
        if (!ctx.dryRun()) {
            signalsFacade.saveImportedAbsence(ctx.organizationId(), current.id(), absence);
        }
        ctx.affectedEmployees().add(employee.id());
        return RowResult.updated(row.number());
    }

    private OrgFacade.EmployeeInfo requireEmployee(ImportParser.ParsedRow row, String column, ImportContext ctx) {
        String reference = required(row, column, 200);
        return ctx.byReference(reference)
                .orElseThrow(() -> new RowFailure(
                        column, "Сотрудник «" + reference + "» не найден в организации"));
    }

    // ------------------------------------------------------------------ разбор значений

    private String required(ImportParser.ParsedRow row, String column, int maxLength) {
        String value = optional(row, column, maxLength);
        if (value == null) {
            fail(column, "Обязательное поле пустое");
        }
        return value;
    }

    private String optional(ImportParser.ParsedRow row, String column, int maxLength) {
        String value = row.get(column);
        if (value == null) {
            return null;
        }
        if (value.length() > maxLength) {
            fail(column, "Значение длиннее " + maxLength + " символов");
        }
        return value;
    }

    private LocalDate date(String raw, String column) {
        for (DateTimeFormatter formatter : new DateTimeFormatter[] {ISO, RU}) {
            try {
                return LocalDate.parse(raw.trim(), formatter);
            } catch (DateTimeParseException ignored) {
                // пробуем следующий формат
            }
        }
        fail(column, "Ожидается дата ГГГГ-ММ-ДД или ДД.ММ.ГГГГ, получено «" + raw + "»");
        return null;
    }

    private BigDecimal decimal(String raw, String column, BigDecimal min, BigDecimal max) {
        String normalized = raw.trim().replace(" ", "").replace('\u00A0', ' ').replace(',', '.');
        BigDecimal value;
        try {
            value = new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            fail(column, "Ожидается число, получено «" + raw + "»");
            return null;
        }
        if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
            fail(column, "Значение вне диапазона " + plain(min) + "…" + plain(max));
        }
        return value;
    }

    private Grade grade(String raw) {
        Map<String, Grade> synonyms = new LinkedHashMap<>();
        synonyms.put("младший", Grade.JUNIOR);
        synonyms.put("middle", Grade.MIDDLE);
        synonyms.put("средний", Grade.MIDDLE);
        synonyms.put("senior", Grade.SENIOR);
        synonyms.put("старший", Grade.SENIOR);
        synonyms.put("lead", Grade.LEAD);
        synonyms.put("ведущий", Grade.LEAD);
        return parseEnum(Grade.class, raw, "grade", "Грейд", synonyms);
    }

    private EmployeeStatus employeeStatus(String raw) {
        Map<String, EmployeeStatus> synonyms = new LinkedHashMap<>();
        synonyms.put("работает", EmployeeStatus.ACTIVE);
        synonyms.put("активен", EmployeeStatus.ACTIVE);
        synonyms.put("отпуск", EmployeeStatus.ON_LEAVE);
        synonyms.put("в_отпуске", EmployeeStatus.ON_LEAVE);
        synonyms.put("ушел", EmployeeStatus.LEFT);
        synonyms.put("уволен", EmployeeStatus.LEFT);
        return parseEnum(EmployeeStatus.class, raw, "status", "Статус", synonyms);
    }

    private com.keepsense.projects.domain.TaskPriority priority(String raw) {
        Map<String, com.keepsense.projects.domain.TaskPriority> synonyms = new LinkedHashMap<>();
        synonyms.put("низкий", com.keepsense.projects.domain.TaskPriority.LOW);
        synonyms.put("обычный", com.keepsense.projects.domain.TaskPriority.NORMAL);
        synonyms.put("средний", com.keepsense.projects.domain.TaskPriority.NORMAL);
        synonyms.put("высокий", com.keepsense.projects.domain.TaskPriority.HIGH);
        synonyms.put("критический", com.keepsense.projects.domain.TaskPriority.CRITICAL);
        return parseEnum(
                com.keepsense.projects.domain.TaskPriority.class, raw, "priority", "Приоритет", synonyms);
    }

    private com.keepsense.projects.domain.TaskStatus taskStatus(String raw) {
        Map<String, com.keepsense.projects.domain.TaskStatus> synonyms = new LinkedHashMap<>();
        synonyms.put("новая", com.keepsense.projects.domain.TaskStatus.TODO);
        synonyms.put("к_выполнению", com.keepsense.projects.domain.TaskStatus.TODO);
        synonyms.put("в_работе", com.keepsense.projects.domain.TaskStatus.IN_PROGRESS);
        synonyms.put("на_проверке", com.keepsense.projects.domain.TaskStatus.REVIEW);
        synonyms.put("готово", com.keepsense.projects.domain.TaskStatus.DONE);
        synonyms.put("завершена", com.keepsense.projects.domain.TaskStatus.DONE);
        synonyms.put("выполнена", com.keepsense.projects.domain.TaskStatus.DONE);
        return parseEnum(
                com.keepsense.projects.domain.TaskStatus.class, raw, "status", "Статус задачи", synonyms);
    }

    private com.keepsense.signals.domain.AbsenceType absenceType(String raw) {
        Map<String, com.keepsense.signals.domain.AbsenceType> synonyms = new LinkedHashMap<>();
        synonyms.put("отпуск", com.keepsense.signals.domain.AbsenceType.VACATION);
        synonyms.put("больничный", com.keepsense.signals.domain.AbsenceType.SICK);
        synonyms.put("болезнь", com.keepsense.signals.domain.AbsenceType.SICK);
        synonyms.put("другое", com.keepsense.signals.domain.AbsenceType.OTHER);
        return parseEnum(
                com.keepsense.signals.domain.AbsenceType.class, raw, "type", "Тип отсутствия", synonyms);
    }

    private com.keepsense.signals.domain.TimeEntrySource timeEntrySource(String raw) {
        Map<String, com.keepsense.signals.domain.TimeEntrySource> synonyms = new LinkedHashMap<>();
        synonyms.put("вручную", com.keepsense.signals.domain.TimeEntrySource.MANUAL);
        synonyms.put("импорт", com.keepsense.signals.domain.TimeEntrySource.IMPORT);
        synonyms.put("задача", com.keepsense.signals.domain.TimeEntrySource.TASK);
        return parseEnum(
                com.keepsense.signals.domain.TimeEntrySource.class, raw, "source", "Источник", synonyms);
    }

    private <E extends Enum<E>> E parseEnum(
            Class<E> type, String raw, String column, String title, Map<String, E> synonyms) {
        String normalized = ImportSchema.normalize(raw);
        E matched = synonyms.get(normalized);
        if (matched != null) {
            return matched;
        }
        for (E value : type.getEnumConstants()) {
            if (value.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return value;
            }
        }
        fail(
                column,
                "Недопустимое значение «" + raw + "» для поля «" + title + "». Допустимо: "
                        + Arrays.stream(type.getEnumConstants())
                                .map(value -> value.name())
                                .collect(Collectors.joining(", ")));
        return null;
    }

    private static Optional<UUID> asUuid(String value) {
        try {
            return Optional.of(UUID.fromString(value.trim()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static boolean sameAmount(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == null && right == null;
        }
        return left.compareTo(right) == 0;
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private void fail(String column, String message) {
        throw new RowFailure(column, message);
    }

    /** Ошибка строки: колонка и причина на русском — ровно то, что попадает в отчёт (FR-IMP-2). */
    private static final class RowFailure extends RuntimeException {

        private final String column;

        private RowFailure(String column, String message) {
            super(message);
            this.column = column;
        }
    }
}
