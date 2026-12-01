package com.keepsense.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.keepsense.actions.domain.ActionOutcome;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.Budget;
import com.keepsense.actions.domain.ExitEvent;
import com.keepsense.actions.domain.ExitType;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.HrActionEvent;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.domain.RewardLevel;
import com.keepsense.actions.repo.BudgetRepository;
import com.keepsense.actions.repo.ExitEventRepository;
import com.keepsense.actions.repo.HrActionEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.actions.repo.RetentionMeasureTypeRepository;
import com.keepsense.actions.service.ActionTypesService;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.Grade;
import com.keepsense.projects.domain.Project;
import com.keepsense.projects.domain.ProjectStatus;
import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import com.keepsense.projects.repo.ProjectRepository;
import com.keepsense.projects.repo.TaskRepository;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.signals.domain.Absence;
import com.keepsense.signals.domain.AbsenceType;
import com.keepsense.signals.domain.ManagerRating;
import com.keepsense.signals.domain.TimeEntry;
import com.keepsense.signals.domain.TimeEntrySource;
import com.keepsense.signals.repo.AbsenceRepository;
import com.keepsense.signals.repo.ManagerRatingRepository;
import com.keepsense.signals.repo.TimeEntryRepository;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.Role;
import com.keepsense.surveys.domain.PulseFrequency;
import com.keepsense.surveys.domain.PulseResponse;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.domain.PulseSchedule;
import com.keepsense.surveys.domain.PulseTemplate;
import com.keepsense.surveys.repo.PulseResponseRepository;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.repo.PulseScheduleRepository;
import com.keepsense.surveys.repo.PulseTemplateRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Наполнение демо-организации (профиль {@code demo}, M6): S1–S8 должны проходить без ручного ввода.
 *
 * <p>Правила:
 * <ul>
 *   <li>данные детерминированы — {@code new Random(42)};</li>
 *   <li>организация уже должна существовать (её создаёт {@code /setup}); иначе в лог уходит подсказка;</li>
 *   <li>повторный запуск ничего не дублирует: сначала проверяется, что демо-данных ещё нет, затем — e-mail
 *       и {@code external_id} каждого сотрудника/задачи.</li>
 * </ul>
 *
 * <p>Наполнитель пишет в репозитории модулей напрямую: это фикстура, а не бизнес-сценарий, и проводить её через
 * публичные фасады (в которых нет создания проектов, часов, оценок, раундов пульса и действий) было бы
 * искусственно. Риск при этом считается настоящим {@link RiskFacade} — чтобы уровни совпадали с продуктом.
 */
@Component
@Profile("demo")
public class DemoDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String DEMO_EMAIL_DOMAIN = "@demo.keepsense.local";
    private static final long SEED = 42L;
    /** Пароль всех демонстрационных учётных записей (документирован в README). */
    private static final String DEMO_PASSWORD = "Str0ngPassw0rd!";
    private static final int DAYS_BACK = 60;

    private static final List<String> NAMES = List.of(
            "Айбек Асанов", "Алина Ким", "Алексей Морозов", "Анастасия Волкова", "Артём Соколов",
            "Асель Осмонова", "Бакыт Жумабеков", "Валерия Кузнецова", "Виктор Лебедев", "Гульнара Ибрагимова",
            "Данияр Токтогулов", "Дарья Новикова", "Дмитрий Орлов", "Елена Смирнова", "Жанар Абдыкадырова",
            "Игорь Васильев", "Ирина Попова", "Камила Садыкова", "Кирилл Зайцев", "Кристина Белова",
            "Максим Фёдоров", "Марина Егорова", "Нурлан Абдрахманов", "Ольга Романова", "Павел Гусев",
            "Руслан Мамытов", "Светлана Титова", "Тимур Бекмуратов", "Юлия Ковалёва", "Ярослав Никитин");

    private static final List<String> POSITIONS = List.of(
            "Инженер-программист", "Старший инженер", "Аналитик", "Тестировщик", "Менеджер продукта",
            "Специалист поддержки", "Менеджер по продажам", "Аккаунт-менеджер", "Системный администратор",
            "Дизайнер интерфейсов");

    private final OrgFacade orgFacade;
    private final RiskFacade riskFacade;
    private final IdentityFacade identityFacade;
    private final ActionTypesService actionTypesService;
    private final RetentionMeasureTypeRepository measureTypes;
    private final ProjectRepository projects;
    private final TaskRepository tasks;
    private final TimeEntryRepository timeEntries;
    private final AbsenceRepository absences;
    private final ManagerRatingRepository ratings;
    private final PulseTemplateRepository pulseTemplates;
    private final PulseScheduleRepository pulseSchedules;
    private final PulseRoundRepository pulseRounds;
    private final PulseResponseRepository pulseResponses;
    private final HrActionRepository actions;
    private final HrActionEventRepository actionEvents;
    private final BudgetRepository budgets;
    private final ExitEventRepository exits;
    private final com.keepsense.settings.SettingsFacade settingsFacade;
    private final ObjectMapper objectMapper;
    private final com.keepsense.identity.repo.UserRepository users;
    private final org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    private boolean seeding;
    private boolean done;

    public DemoDataSeeder(
            OrgFacade orgFacade,
            RiskFacade riskFacade,
            IdentityFacade identityFacade,
            ActionTypesService actionTypesService,
            RetentionMeasureTypeRepository measureTypes,
            ProjectRepository projects,
            TaskRepository tasks,
            TimeEntryRepository timeEntries,
            AbsenceRepository absences,
            ManagerRatingRepository ratings,
            PulseTemplateRepository pulseTemplates,
            PulseScheduleRepository pulseSchedules,
            PulseRoundRepository pulseRounds,
            PulseResponseRepository pulseResponses,
            HrActionRepository actions,
            HrActionEventRepository actionEvents,
            BudgetRepository budgets,
            ExitEventRepository exits,
            com.keepsense.settings.SettingsFacade settingsFacade,
            ObjectMapper objectMapper,
            com.keepsense.identity.repo.UserRepository users,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        this.orgFacade = orgFacade;
        this.riskFacade = riskFacade;
        this.identityFacade = identityFacade;
        this.actionTypesService = actionTypesService;
        this.measureTypes = measureTypes;
        this.projects = projects;
        this.tasks = tasks;
        this.timeEntries = timeEntries;
        this.absences = absences;
        this.ratings = ratings;
        this.pulseTemplates = pulseTemplates;
        this.pulseSchedules = pulseSchedules;
        this.pulseRounds = pulseRounds;
        this.pulseResponses = pulseResponses;
        this.actions = actions;
        this.actionEvents = actionEvents;
        this.budgets = budgets;
        this.exits = exits;
        this.settingsFacade = settingsFacade;
        this.objectMapper = objectMapper;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Старт приложения: если организация уже создана (повторный запуск демо), наполняем сразу.
     *
     * <p>Слушатель {@code ApplicationReadyEvent}, а не {@code ApplicationRunner}: бин не должен реализовывать
     * интерфейсы, иначе {@code @EnableAsync} (по умолчанию JDK-прокси) спрячет методы-слушатели событий.
     */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady(ApplicationReadyEvent event) {
        seedIfPossible("старт приложения");
    }

    /**
     * Организация появляется после {@code /setup}: подхватываем её сразу после коммита, чтобы демо было готово
     * без перезапуска. Слушатель асинхронный — запрос настройки не ждёт наполнения.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEmployeeChanged(Events.EmployeeChanged event) {
        seedIfPossible("создание организации");
    }

    /** Идемпотентный вход: параллельные вызовы и повторные старты ничего не дублируют. */
    public synchronized void seedIfPossible(String reason) {
        if (done || seeding) {
            return;
        }
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            log.info(
                    "Демо-режим: организация ещё не создана. Откройте /setup, создайте организацию — "
                            + "демо-данные появятся автоматически (или перезапустите приложение).");
            return;
        }
        List<OrgFacade.EmployeeInfo> existing = orgFacade.allEmployees(organization.id());
        if (existing.size() > 1) {
            done = true;
            log.info("Демо-режим: в организации уже есть данные ({} сотрудников) — наполнение пропущено", existing.size());
            return;
        }
        seeding = true;
        try {
            seed(organization, existing.isEmpty() ? null : existing.get(0));
            done = true;
            log.info("Демо-данные созданы ({})", reason);
        } catch (RuntimeException e) {
            log.error("Не удалось создать демо-данные: {}", e.getMessage(), e);
        } finally {
            seeding = false;
        }
    }

    // ------------------------------------------------------------------ сценарий

    /**
     * Демо-учётки: владелец (создаётся через /setup), HR, руководитель и сотрудник — чтобы можно было показать
     * все четыре роли. Пароль один, документирован в README; в продакшене профиль demo выключен.
     */
    private void seedDemoAccounts(
            UUID organizationId,
            UUID ownerEmployeeId,
            OrgFacade.EmployeeInfo manager,
            OrgFacade.EmployeeInfo employee) {
        createDemoUser(organizationId, ownerEmployeeId, "owner@demo.test", Role.OWNER);
        OrgFacade.EmployeeInfo hr = createEmployee(
                organizationId,
                "Мария HR",
                "hr@demo.test",
                null,
                "HR-менеджер",
                Grade.SENIOR,
                ownerEmployeeId,
                LocalDate.now().minusMonths(30),
                new BigDecimal("95000.00"),
                "DEMO-HR");
        createDemoUser(organizationId, hr.id(), "hr@demo.test", Role.HR);
        if (manager != null) {
            createDemoUser(organizationId, manager.id(), "manager@demo.test", Role.MANAGER);
        }
        if (employee != null) {
            createDemoUser(organizationId, employee.id(), "employee@demo.test", Role.EMPLOYEE);
        }
        log.info("Демо-учётки: owner@demo.test (OWNER), hr@demo.test (HR), manager@demo.test (MANAGER), "
                + "employee@demo.test (EMPLOYEE); пароль {}", DEMO_PASSWORD);
    }

    private void createDemoUser(UUID organizationId, UUID employeeId, String email, Role role) {
        if (employeeId == null) {
            return;
        }
        if (users.findByOrganizationIdAndEmailIgnoreCase(organizationId, email).isPresent()
                || users.findByEmployeeId(employeeId).isPresent()) {
            return;
        }
        com.keepsense.identity.domain.User user = new com.keepsense.identity.domain.User();
        user.setOrganizationId(organizationId);
        user.setEmployeeId(employeeId);
        user.setEmail(email);
        user.setRole(role);
        user.setStatus(com.keepsense.identity.domain.UserStatus.ACTIVE);
        user.setPasswordHash(passwordEncoder.encode(DEMO_PASSWORD));
        users.save(user);
    }
    private void seed(OrgFacade.OrgInfo organization, OrgFacade.EmployeeInfo owner) {
        UUID organizationId = organization.id();
        ZoneId zone = ZoneId.of(organization.timezone());
        LocalDate today = LocalDate.now(zone);
        Random random = new Random(SEED);
        UUID ownerEmployeeId = owner == null ? null : owner.id();
        UUID actorUserId = actorUserId(organizationId);

        OrgFacade.DepartmentInfo development = orgFacade.createDepartment(organizationId, "Разработка", null);
        OrgFacade.DepartmentInfo sales = orgFacade.createDepartment(organizationId, "Продажи", null);
        OrgFacade.DepartmentInfo support = orgFacade.createDepartment(organizationId, "Поддержка", null);
        List<OrgFacade.DepartmentInfo> departments = List.of(development, sales, support);

        List<OrgFacade.EmployeeInfo> active = new ArrayList<>();
        OrgFacade.EmployeeInfo demoEmployee = null;
        Map<UUID, OrgFacade.EmployeeInfo> managers = new LinkedHashMap<>();
        List<String> names = new ArrayList<>(NAMES);
        int nameIndex = 0;

        // 3 руководителя подразделений.
        for (OrgFacade.DepartmentInfo department : departments) {
            String fullName = names.get(nameIndex++);
            OrgFacade.EmployeeInfo head = createEmployee(
                    organizationId,
                    fullName,
                    email(fullName, nameIndex),
                    department.id(),
                    "Руководитель подразделения",
                    Grade.LEAD,
                    ownerEmployeeId,
                    today.minusMonths(48 + random.nextInt(24)),
                    salary(Grade.LEAD, random, false),
                    "DEMO-EMP-" + (100 + nameIndex));
            active.add(head);
            managers.put(department.id(), head);
        }

        // 7 сотрудников в каждом подразделении.
        for (OrgFacade.DepartmentInfo department : departments) {
            OrgFacade.EmployeeInfo head = managers.get(department.id());
            for (int index = 0; index < 7; index++) {
                String fullName = names.get(nameIndex++);
                Grade grade = switch (index % 4) {
                    case 0 -> Grade.JUNIOR;
                    case 1, 2 -> Grade.MIDDLE;
                    default -> Grade.SENIOR;
                };
                boolean lowSalary = index == 3;
                boolean young = index == 0 && department == development;
                LocalDate hireDate = young
                        ? today.minusMonths(2 + random.nextInt(6))
                        : today.minusMonths(18 + random.nextInt(48));
                OrgFacade.EmployeeInfo employee = createEmployee(
                        organizationId,
                        fullName,
                        email(fullName, nameIndex),
                        department.id(),
                        POSITIONS.get(random.nextInt(POSITIONS.size())),
                        grade,
                        head.id(),
                        hireDate,
                        salary(grade, random, lowSalary),
                        "DEMO-EMP-" + (100 + nameIndex));
                active.add(employee);
                if (young) {
                    demoEmployee = employee;
                }
            }
        }

        // Три ушедших сотрудника: нужны для метрик удержания и качества модели.
        for (int index = 0; index < 3; index++) {
            String fullName = names.get(nameIndex++);
            OrgFacade.EmployeeInfo employee = createEmployee(
                    organizationId,
                    fullName,
                    email(fullName, nameIndex),
                    departments.get(index % departments.size()).id(),
                    "Специалист",
                    Grade.MIDDLE,
                    ownerEmployeeId,
                    today.minusMonths(26 + index * 6),
                    salary(Grade.MIDDLE, random, false),
                    "DEMO-LEFT-" + (index + 1));
            LocalDate leftAt = today.minusDays(20L + index * 25L);
            orgFacade.markLeft(organizationId, employee.id(), leftAt);
            ExitEvent exit = new ExitEvent();
            exit.setOrganizationId(organizationId);
            exit.setEmployeeId(employee.id());
            exit.setLeftAt(leftAt);
            exit.setType(index == 1 ? ExitType.INVOLUNTARY : ExitType.VOLUNTARY);
            exit.setReasonCategory(List.of("Зарплата", "Нагрузка", "Развитие").get(index));
            exit.setComment("Демонстрационный уход для оценки модели");
            exit.setRiskLevel90dBefore(index == 0 ? "HIGH" : "MEDIUM");
            exits.save(exit);
        }

        // Демонстрационные учётные записи по одной на роль: без них сценарии S2 и S7 не показать.
        seedDemoAccounts(organizationId, ownerEmployeeId, managers.get(development.id()), demoEmployee);

        // Проекты: 4, владельцы — руководители подразделений.
        List<Project> projectsList = List.of(
                project(organizationId, "Платформа", "Внутренняя платформа компании", managers.get(development.id()),
                        today.minusDays(120), today.plusDays(90), active, "DEMO-PRJ-1"),
                project(organizationId, "Мобильное приложение", "Клиентское приложение", managers.get(development.id()),
                        today.minusDays(90), today.plusDays(120), active, "DEMO-PRJ-2"),
                project(organizationId, "Миграция данных", "Перенос данных в новую модель", managers.get(support.id()),
                        today.minusDays(70), today.plusDays(20), active, "DEMO-PRJ-3"),
                project(organizationId, "Клиентский портал", "Личный кабинет клиента", managers.get(sales.id()),
                        today.minusDays(40), today.plusDays(160), active, "DEMO-PRJ-4"));

        // Задачи: часть в срок, часть с просрочкой, часть в работе.
        int taskCounter = 0;
        for (OrgFacade.EmployeeInfo employee : active) {
            for (int index = 0; index < 5; index++) {
                Project project = projectsList.get(random.nextInt(projectsList.size()));
                LocalDate dueDate;
                TaskStatus status;
                LocalDate completedOn = null;
                switch (index) {
                    case 0 -> {
                        dueDate = today.minusDays(10 + random.nextInt(40));
                        completedOn = dueDate.minusDays(random.nextInt(3));
                        status = TaskStatus.DONE;
                    }
                    case 1 -> {
                        dueDate = today.minusDays(5 + random.nextInt(30));
                        completedOn = dueDate.plusDays(2 + random.nextInt(5));
                        status = TaskStatus.DONE;
                    }
                    case 2 -> {
                        dueDate = today.plusDays(3 + random.nextInt(25));
                        status = TaskStatus.IN_PROGRESS;
                    }
                    case 3 -> {
                        dueDate = today.minusDays(1 + random.nextInt(12));
                        status = TaskStatus.TODO;
                    }
                    default -> {
                        dueDate = today.plusDays(10 + random.nextInt(30));
                        status = TaskStatus.TODO;
                    }
                }
                Task task = new Task();
                task.setOrganizationId(organizationId);
                task.setProjectId(project.getId());
                task.setTitle("Задача «" + project.getName() + "» №" + (++taskCounter));
                task.setDescription("Демонстрационная задача для сценариев S1–S8");
                task.setAssigneeId(employee.id());
                task.setPriority(TaskPriority.values()[random.nextInt(TaskPriority.values().length)]);
                task.setEstimateHours(BigDecimal.valueOf(4L + random.nextInt(37)).setScale(1, RoundingMode.HALF_UP));
                task.setPlannedStart(dueDate.minusDays(14));
                task.setDueDate(dueDate);
                task.setStatus(status);
                task.setExternalId("DEMO-TASK-" + taskCounter);
                if (status == TaskStatus.DONE) {
                    task.setCompletedAt(completedOn.atStartOfDay(ZoneOffset.UTC).toInstant());
                }
                tasks.save(task);
            }
        }

        // Отсутствия: 6 сотрудников, затем часы не пишем в эти дни.
        Map<UUID, Set<LocalDate>> absenceDays = new HashMap<>();
        int[] absenceOwners = {2, 7, 11, 15, 19, 22};
        for (int index = 0; index < absenceOwners.length && index < active.size(); index++) {
            OrgFacade.EmployeeInfo employee = active.get(absenceOwners[index]);
            LocalDate from = today.minusDays(20 + index * 5L);
            int length = index % 2 == 0 ? 5 : 2;
            LocalDate to = from.plusDays(length - 1L);
            Absence absence = new Absence();
            absence.setOrganizationId(organizationId);
            absence.setEmployeeId(employee.id());
            absence.setDateFrom(from);
            absence.setDateTo(to);
            absence.setType(index % 2 == 0 ? AbsenceType.VACATION : AbsenceType.SICK);
            absence.setExternalId("DEMO-ABS-" + (index + 1));
            absences.save(absence);
            Set<LocalDate> days = absenceDays.computeIfAbsent(employee.id(), key -> new HashSet<>());
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                days.add(date);
            }
        }

        // Часы за 60 дней: у части людей — переработки, чтобы риск и KPI были разными.
        List<OrgFacade.EmployeeInfo> overloaded = active.subList(3, Math.min(9, active.size()));
        List<TimeEntry> entries = new ArrayList<>();
        for (OrgFacade.EmployeeInfo employee : active) {
            Set<LocalDate> skip = absenceDays.getOrDefault(employee.id(), Set.of());
            boolean heavy = overloaded.contains(employee);
            for (int day = DAYS_BACK - 1; day >= 0; day--) {
                LocalDate date = today.minusDays(day);
                if (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    continue;
                }
                if (skip.contains(date)) {
                    continue;
                }
                int hours = heavy && random.nextInt(100) < 40 ? 10 + random.nextInt(3) : 7 + random.nextInt(3);
                TimeEntry entry = new TimeEntry();
                entry.setOrganizationId(organizationId);
                entry.setEmployeeId(employee.id());
                entry.setDate(date);
                entry.setHours(BigDecimal.valueOf(hours).setScale(1, RoundingMode.HALF_UP));
                entry.setSource(TimeEntrySource.IMPORT);
                entries.add(entry);
            }
        }
        timeEntries.saveAll(entries);

        // Оценки руководителя за два прошедших месяца.
        YearMonth current = YearMonth.from(today);
        List<ManagerRating> ratingRows = new ArrayList<>();
        for (OrgFacade.EmployeeInfo employee : active) {
            UUID ratedBy = employee.managerId() == null ? ownerEmployeeId : employee.managerId();
            for (int offset = 1; offset <= 2; offset++) {
                ManagerRating rating = new ManagerRating();
                rating.setOrganizationId(organizationId);
                rating.setEmployeeId(employee.id());
                rating.setRatedBy(ratedBy);
                rating.setPeriod(current.minusMonths(offset).atDay(1));
                rating.setRating((short) (3 + random.nextInt(3)));
                rating.setComment(offset == 1 ? "Оценка за прошлый месяц" : "Оценка за позапрошлый месяц");
                ratingRows.add(rating);
            }
        }
        ratings.saveAll(ratingRows);

        // Пульс: активный шаблон, расписание и три раунда (два закрытых и один открытый).
        PulseTemplate template = pulseTemplate(organizationId);
        PulseSchedule schedule = new PulseSchedule();
        schedule.setOrganizationId(organizationId);
        schedule.setFrequency(PulseFrequency.WEEKLY);
        schedule.setWeekday((short) 1);
        schedule.setWindowDays((short) 2);
        schedule.setEnabled(false); // раунды создаются детерминированно, а не планировщиком
        pulseSchedules.save(schedule);

        createRound(organizationId, template, active, today.minusDays(35), 2, zone, random);
        createRound(organizationId, template, active, today.minusDays(7), 2, zone, random);
        createRound(organizationId, template, active, today.minusDays(1), 2, zone, random);

        // Бюджет на текущий квартал.
        LocalDate quarterStart = today.withMonth(((today.getMonthValue() - 1) / 3) * 3 + 1).withDayOfMonth(1);
        Budget budget = new Budget();
        budget.setOrganizationId(organizationId);
        budget.setDepartmentId(null);
        budget.setPeriodStart(quarterStart);
        budget.setPeriodEnd(quarterStart.plusMonths(3).minusDays(1));
        budget.setAmount(BigDecimal.valueOf(600_000));
        budget.setCurrency(organization.currency());
        Budget savedBudget = budgets.save(budget);

        // Снимки риска — настоящим пересчётом, чтобы уровень совпадал с продуктом.
        // Пороги настраиваются до пересчёта: синтетические данные «сжаты» по шкале баллов, и на заводских
        // 33/66 демо не показало бы ни одного HIGH — а именно его проверяет сценарий S1.
        configureDemoRiskThresholds(organizationId, actorUserId);
        int recalculated = 0;
        for (OrgFacade.EmployeeInfo employee : active) {
            try {
                riskFacade.recalculate(organizationId, employee.id(), RiskTrigger.NIGHTLY);
                recalculated++;
            } catch (RuntimeException e) {
                log.warn("Демо: риск для {} не рассчитан: {}", employee.fullName(), e.getMessage());
            }
        }

        // Действия в разных статусах: предложены, утверждены, просрочены, выполнены, отклонены.
        int created = createActions(organizationId, active, actorUserId, savedBudget, organization.currency(), today);

        log.info(
                "Демо: {} сотрудников ({} активных), {} проектов, {} задач, {} записей часов, "
                        + "{} действий, риск пересчитан у {}",
                active.size() + 3,
                active.size(),
                projectsList.size(),
                taskCounter,
                entries.size(),
                created,
                recalculated);
    }

    // ------------------------------------------------------------------ настройки демо

    /**
     * Демо-пороги риска (14/24 вместо 33/66): на синтетических данных баллы лежат в диапазоне 0–32, и с
     * заводскими порогами все сотрудники оказались бы LOW. Настройки меняются только если организация ещё
     * на значениях по умолчанию — ручные настройки пользователя не перетираются.
     */
    private void configureDemoRiskThresholds(UUID organizationId, UUID actorUserId) {
        com.keepsense.settings.SettingsFacade.RiskSettings current = settingsFacade.risk(organizationId);
        if (current.lowThreshold() != 33 || current.highThreshold() != 66) {
            return;
        }
        settingsFacade.update(
                organizationId,
                com.keepsense.settings.service.SettingsService.RISK_LOW,
                objectMapper.getNodeFactory().numberNode(14),
                actorUserId);
        settingsFacade.update(
                organizationId,
                com.keepsense.settings.service.SettingsService.RISK_HIGH,
                objectMapper.getNodeFactory().numberNode(24),
                actorUserId);
        log.info("Демо: пороги риска выставлены 14/24, чтобы в радаре были HIGH и MEDIUM");

        // Лимит утверждения HR снижен, чтобы сценарий S3 («премия уходит владельцу») был виден сразу.
        if (settingsFacade.rewards(organizationId).hrApprovalLimit().compareTo(new BigDecimal("20000")) == 0) {
            settingsFacade.update(
                    organizationId,
                    com.keepsense.settings.service.SettingsService.REWARD_HR_LIMIT,
                    objectMapper.getNodeFactory().numberNode(10000),
                    actorUserId);
        }
    }

    // ------------------------------------------------------------------ сотрудники

    private OrgFacade.EmployeeInfo createEmployee(
            UUID organizationId,
            String fullName,
            String email,
            UUID departmentId,
            String position,
            Grade grade,
            UUID managerId,
            LocalDate hireDate,
            BigDecimal salary,
            String externalId) {
        return orgFacade.createEmployee(
                organizationId,
                new OrgFacade.CreateEmployeeCommand(
                        fullName, email, departmentId, position, grade, managerId, hireDate, salary, externalId));
    }

    private String email(String fullName, int index) {
        String transliterated = fullName.toLowerCase(java.util.Locale.ROOT)
                .replace('ё', 'e')
                .replaceAll("[^a-zа-я0-9\\s]", "")
                .trim()
                .replaceAll("\\s+", ".");
        return "demo" + index + "." + Math.abs(transliterated.hashCode()) + DEMO_EMAIL_DOMAIN;
    }

    private BigDecimal salary(Grade grade, Random random, boolean low) {
        long base = switch (grade) {
            case JUNIOR -> 60_000;
            case MIDDLE -> 90_000;
            case SENIOR -> 130_000;
            case LEAD -> 170_000;
        };
        long value = base + random.nextInt(15_000) - 5_000L;
        if (low) {
            value = Math.round(value * 0.62);
        }
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ проекты и пульс

    private Project project(
            UUID organizationId,
            String name,
            String description,
            OrgFacade.EmployeeInfo owner,
            LocalDate start,
            LocalDate end,
            List<OrgFacade.EmployeeInfo> members,
            String externalId) {
        Project project = new Project();
        project.setOrganizationId(organizationId);
        project.setName(name);
        project.setDescription(description);
        project.setOwnerId(owner == null ? null : owner.id());
        project.setPlannedStart(start);
        project.setPlannedEnd(end);
        project.setStatus(ProjectStatus.ACTIVE);
        project.setExternalId(externalId);
        for (OrgFacade.EmployeeInfo member : members) {
            project.getMemberIds().add(member.id());
        }
        return projects.save(project);
    }

    private PulseTemplate pulseTemplate(UUID organizationId) {
        List<Map<String, String>> questions = List.of(
                Map.of("id", "q1", "text", "Мне комфортна моя рабочая нагрузка"),
                Map.of("id", "q2", "text", "Я понимаю, зачем нужна моя работа"),
                Map.of("id", "q3", "text", "Я чувствую поддержку руководителя"),
                Map.of("id", "q4", "text", "Я вижу для себя перспективу в компании"));
        ArrayNode array = objectMapper.createArrayNode();
        for (Map<String, String> question : questions) {
            ObjectNode node = objectMapper.createObjectNode();
            node.put("id", question.get("id"));
            node.put("text", question.get("text"));
            array.add(node);
        }
        PulseTemplate template = new PulseTemplate();
        template.setOrganizationId(organizationId);
        template.setVersion(1);
        template.setQuestions(array);
        template.setNoticeText("Ответы используются обезличенно: индивидуальные значения не показываются руководителю.");
        template.setActive(true);
        return pulseTemplates.save(template);
    }

    private void createRound(
            UUID organizationId,
            PulseTemplate template,
            List<OrgFacade.EmployeeInfo> active,
            LocalDate opensOn,
            int windowDays,
            ZoneId zone,
            Random random) {
        Instant opensAt = opensOn.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant();
        Instant closesAt = opensOn.plusDays(windowDays).atTime(LocalTime.of(18, 0)).atZone(zone).toInstant();
        PulseRound round = new PulseRound();
        round.setOrganizationId(organizationId);
        round.setTemplateId(template.getId());
        round.setOpensAt(opensAt);
        round.setClosesAt(closesAt);
        round.setInvitedCount(active.size());
        PulseRound saved = pulseRounds.save(round);
        int[] distribution = {1, 2, 3, 3, 4, 4, 4, 5, 5, 3};
        for (OrgFacade.EmployeeInfo employee : active) {
            if (random.nextInt(100) >= 75) {
                continue;
            }
            ObjectNode answers = objectMapper.createObjectNode();
            for (String questionId : List.of("q1", "q2", "q3", "q4")) {
                answers.put(questionId, distribution[random.nextInt(distribution.length)]);
            }
            PulseResponse response = new PulseResponse();
            response.setOrganizationId(organizationId);
            response.setRoundId(saved.getId());
            response.setEmployeeId(employee.id());
            response.setAnswers(answers);
            response.setSubmittedAt(opensAt.plusSeconds(3600L + random.nextInt(15) * 3600L));
            response.setDraft(false);
            pulseResponses.save(response);
        }
    }

    // ------------------------------------------------------------------ действия

    private int createActions(
            UUID organizationId,
            List<OrgFacade.EmployeeInfo> active,
            UUID actorUserId,
            Budget budget,
            String currency,
            LocalDate today) {
        if (actorUserId == null || active.size() < 8) {
            log.warn("Демо: действия не созданы — нет пользователя-владельца или сотрудников");
            return 0;
        }
        actionTypesService.ensureSeeded(organizationId);
        Map<String, UUID> types = new LinkedHashMap<>();
        for (RetentionMeasureType type : measureTypes.findByOrganizationIdOrderBySortAsc(organizationId)) {
            types.put(type.getCode(), type.getId());
        }
        List<HrAction> planned = new ArrayList<>();
        UUID responsible = active.get(0).id();

        planned.add(action(organizationId, active.get(3).id(), ActionType.RETENTION_MEASURE,
                types.get("WORKLOAD_REVIEW"), "Пересмотр нагрузки", "Сотрудник перегружен: обсудить приоритеты задач",
                actorUserId, responsible, today.plusDays(14), ActionStatus.PROPOSED, null, null, currency, null));
        planned.add(action(organizationId, active.get(5).id(), ActionType.BONUS, null, "Премия за результат",
                "Высокий вклад в релиз: предложить премию уровня S", actorUserId, responsible, today.plusDays(10),
                ActionStatus.PROPOSED, RewardLevel.S, amount(active.get(5), 5), currency, null));
        planned.add(action(organizationId, active.get(1).id(), ActionType.BONUS, null, "Премия уровня L",
                "Удержать ключевого руководителя подразделения: предложение выше лимита HR", actorUserId, responsible,
                today.plusDays(12), ActionStatus.PROPOSED, RewardLevel.L, amount(active.get(1), 15), currency, null));        planned.add(action(organizationId, active.get(7).id(), ActionType.RETENTION_MEASURE,
                types.get("ONE_ON_ONE_PERSPECTIVES"), "Разговор о перспективах",
                "Обсудить развитие и следующую роль", actorUserId, responsible, today.plusDays(7),
                ActionStatus.APPROVED, null, null, currency, null));
        HrAction overdue = action(organizationId, active.get(9).id(), ActionType.RETENTION_MEASURE,
                types.get("TRAINING_CERTIFICATION"), "Обучение и сертификация",
                "Оплатить курс: срок прошёл, работа не закрыта", actorUserId, responsible, today.minusDays(3),
                ActionStatus.APPROVED, null, null, currency, null);
        planned.add(overdue);
        HrAction done = action(organizationId, active.get(11).id(), ActionType.RETENTION_MEASURE,
                types.get("MENTOR"), "Наставник", "Закрепить наставника на квартал", actorUserId, responsible,
                today.minusDays(20), ActionStatus.DONE, null, null, currency, null);
        done.setOutcome(ActionOutcome.EFFECTIVE);
        done.setOutcomeComment("Наставник назначен, сотрудник остался");
        done.setDoneAt(Instant.now().minusSeconds(10L * 24 * 3600));
        planned.add(done);
        HrAction paid = action(organizationId, active.get(13).id(), ActionType.BONUS, null, "Квартальная премия",
                "Премия по итогам квартала", actorUserId, responsible, today.minusDays(30), ActionStatus.DONE,
                RewardLevel.M, amount(active.get(13), 10), currency, budget.getId());
        paid.setOutcome(ActionOutcome.EFFECTIVE);
        paid.setOutcomeComment("Премия выплачена");
        paid.setDoneAt(Instant.now().minusSeconds(20L * 24 * 3600));
        planned.add(paid);
        planned.add(action(organizationId, active.get(15).id(), ActionType.RETENTION_MEASURE,
                types.get("FLEXIBLE_SCHEDULE"), "Гибкий график", "Согласовать гибкое начало дня", actorUserId,
                responsible, today.minusDays(15), ActionStatus.REJECTED, null, null, currency, null));
        planned.add(action(organizationId, active.get(17).id(), ActionType.RETENTION_MEASURE,
                types.get("OTHER"), "Другое", "Предложение отменено: сотрудник переведён в другой проект",
                actorUserId, responsible, today.plusDays(30), ActionStatus.CANCELLED, null, null, currency, null));

        for (HrAction action : planned) {
            HrAction saved = actions.save(action);
            event(saved, com.keepsense.actions.domain.ActionEventType.CREATED, actorUserId, null,
                    ActionStatus.PROPOSED, "Демо-действие");
            if (saved.getStatus() == ActionStatus.APPROVED || saved.getStatus() == ActionStatus.DONE) {
                event(saved, com.keepsense.actions.domain.ActionEventType.APPROVED, actorUserId,
                        ActionStatus.PROPOSED, ActionStatus.APPROVED, "Демо-согласование");
            }
            if (saved.getStatus() == ActionStatus.DONE) {
                event(saved, com.keepsense.actions.domain.ActionEventType.DONE, actorUserId,
                        ActionStatus.APPROVED, ActionStatus.DONE, "Демо-исполнение");
            }
            if (saved.getStatus() == ActionStatus.REJECTED) {
                event(saved, com.keepsense.actions.domain.ActionEventType.REJECTED, actorUserId,
                        ActionStatus.PROPOSED, ActionStatus.REJECTED, "Демо-отказ");
            }
            if (saved.getStatus() == ActionStatus.CANCELLED) {
                event(saved, com.keepsense.actions.domain.ActionEventType.CANCELLED, actorUserId,
                        ActionStatus.PROPOSED, ActionStatus.CANCELLED, "Демо-отмена");
            }
        }
        return planned.size();
    }

    private HrAction action(
            UUID organizationId,
            UUID employeeId,
            ActionType type,
            UUID measureTypeId,
            String title,
            String description,
            UUID proposedBy,
            UUID responsibleId,
            LocalDate dueDate,
            ActionStatus status,
            RewardLevel rewardLevel,
            BigDecimal amount,
            String currency,
            UUID budgetId) {
        HrAction action = new HrAction();
        action.setOrganizationId(organizationId);
        action.setEmployeeId(employeeId);
        action.setType(type);
        action.setMeasureTypeId(measureTypeId);
        action.setTitle(title);
        action.setDescription(description);
        action.setProposedBy(proposedBy);
        action.setResponsibleId(responsibleId);
        action.setDueDate(dueDate);
        action.setStatus(status);
        action.setRewardLevel(rewardLevel);
        action.setAmount(amount);
        action.setCurrency(currency);
        action.setBudgetId(budgetId);
        ObjectNode basis = objectMapper.createObjectNode();
        basis.put("createdAt", Instant.now().toString());
        basis.put("riskLevel", "MEDIUM");
        basis.put("riskScore", 55);
        action.setBasis(basis);
        if (status != ActionStatus.PROPOSED) {
            action.setDecidedBy(proposedBy);
            action.setDecidedAt(Instant.now().minusSeconds(5L * 24 * 3600));
        }
        return action;
    }

    private BigDecimal amount(OrgFacade.EmployeeInfo employee, int percent) {
        BigDecimal salary = employee.salary() == null ? BigDecimal.valueOf(90_000) : employee.salary();
        return salary.multiply(BigDecimal.valueOf(percent))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private void event(
            HrAction action,
            com.keepsense.actions.domain.ActionEventType type,
            UUID actorId,
            ActionStatus from,
            ActionStatus to,
            String comment) {
        HrActionEvent event = new HrActionEvent();
        event.setOrganizationId(action.getOrganizationId());
        event.setActionId(action.getId());
        event.setType(type);
        event.setActorId(actorId);
        event.setFromStatus(from);
        event.setToStatus(to);
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("comment", comment);
        event.setPayload(payload);
        event.setAt(Instant.now());
        actionEvents.save(event);
    }

    private UUID actorUserId(UUID organizationId) {
        List<IdentityFacade.UserInfo> owners = identityFacade.activeUsersByRole(organizationId, Role.OWNER);
        if (!owners.isEmpty()) {
            return owners.getFirst().userId();
        }
        List<IdentityFacade.UserInfo> users = identityFacade.users(organizationId);
        return users.isEmpty() ? null : users.getFirst().userId();
    }
}

