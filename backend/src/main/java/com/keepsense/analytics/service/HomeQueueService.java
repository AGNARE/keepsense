package com.keepsense.analytics.service;

import com.keepsense.actions.ActionsFacade;
import com.keepsense.analytics.api.HomeQueueDto;
import com.keepsense.imports.ImportsFacade;
import com.keepsense.oneonone.OneOnOneFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Role;
import com.keepsense.shared.web.QueueCountsPort;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.surveys.SurveysFacade;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * «Моя очередь» по ролям (FR-HOME-1, ТЗ 10.5) и счётчики меню (FR-HOME-2).
 *
 * <p>Очередь — единственный источник «что делать сейчас»: каждый элемент — конкретная сущность с постоянной ссылкой.
 * Счётчики {@code /me} считаются из тех же блоков, поэтому всегда совпадают с их размерами; ключи, для которых у роли
 * нет блока, равны нулю.
 */
@Service
@Transactional(readOnly = true)
public class HomeQueueService implements QueueCountsPort {

    /** Ключи счётчиков меню (FR-HOME-2, контракт {@code /me}). */
    public static final List<String> COUNT_KEYS =
            List.of("toDecide", "toApprove", "overdue", "myTasks", "pulse", "oneOnOnes", "rating", "teamAttention");

    private static final int LIMIT = 10;
    private static final int RATING_DEADLINE_DAY = 5;

    private final OrgFacade orgFacade;
    private final RiskFacade riskFacade;
    private final SignalsFacade signalsFacade;
    private final ActionsFacade actionsFacade;
    private final ProjectsFacade projectsFacade;
    private final SurveysFacade surveysFacade;
    private final OneOnOneFacade oneOnOneFacade;
    private final ImportsFacade importsFacade;
    private final CurrentUserProvider currentUserProvider;

    public HomeQueueService(
            OrgFacade orgFacade,
            RiskFacade riskFacade,
            SignalsFacade signalsFacade,
            ActionsFacade actionsFacade,
            ProjectsFacade projectsFacade,
            SurveysFacade surveysFacade,
            OneOnOneFacade oneOnOneFacade,
            ImportsFacade importsFacade,
            CurrentUserProvider currentUserProvider) {
        this.orgFacade = orgFacade;
        this.riskFacade = riskFacade;
        this.signalsFacade = signalsFacade;
        this.actionsFacade = actionsFacade;
        this.projectsFacade = projectsFacade;
        this.surveysFacade = surveysFacade;
        this.oneOnOneFacade = oneOnOneFacade;
        this.importsFacade = importsFacade;
        this.currentUserProvider = currentUserProvider;
    }

    public HomeQueueDto queue() {
        AuthPrincipal principal = currentUserProvider.require();
        return build(principal.organizationId(), principal.userId(), principal.employeeId(), principal.role());
    }

    @Override
    public Map<String, Long> counts(UUID organizationId, UUID userId, UUID employeeId, Role role) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String key : COUNT_KEYS) {
            counts.put(key, 0L);
        }
        for (Block block : blocks(organizationId, userId, employeeId, role)) {
            if (block.countKey() != null) {
                counts.put(block.countKey(), block.count());
            }
        }
        return counts;
    }

    private HomeQueueDto build(UUID organizationId, UUID userId, UUID employeeId, Role role) {
        List<Block> blocks = blocks(organizationId, userId, employeeId, role);
        List<HomeQueueDto.BlockDto> dtoBlocks = blocks.stream()
                .map(block -> new HomeQueueDto.BlockDto(
                        block.id(), block.title(), block.count(), block.allTo(), block.items()))
                .toList();
        return new HomeQueueDto(role.name(), kpis(organizationId, role, blocks, employeeId), dtoBlocks);
    }

    private List<Block> blocks(UUID organizationId, UUID userId, UUID employeeId, Role role) {
        Ctx ctx = context(organizationId, employeeId, role);
        return switch (role) {
            case HR -> hr(ctx, userId);
            case MANAGER -> manager(ctx, userId);
            case OWNER -> owner(ctx, userId);
            case EMPLOYEE -> employee(ctx);
        };
    }

    // ------------------------------------------------------------------ HR

    private List<Block> hr(Ctx ctx, UUID userId) {
        List<UUID> ids = employeeIds(ctx.employees());
        Map<UUID, RiskFacade.RiskView> risk = latestRisk(ctx.orgId(), ids);
        Set<UUID> withAction = actionsFacade.withActiveAction(ctx.orgId(), ids);

        List<RiskFacade.RiskView> toDecide = risk.values().stream()
                .filter(view -> view.level() == RiskLevel.HIGH)
                .filter(view -> !withAction.contains(view.employeeId()))
                .sorted(Comparator.comparing(
                        (RiskFacade.RiskView view) -> view.score() == null ? -1 : view.score())
                        .reversed())
                .toList();

        List<Block> blocks = new ArrayList<>();
        blocks.add(block(
                "to-decide",
                "toDecide",
                "Требуют решения",
                "/risk?level=HIGH&hasActiveAction=false",
                toDecide.size(),
                toDecide.stream().map(view -> employeeItem(ctx, view, "danger")).toList()));

        List<ActionsFacade.ActionBrief> approvals = actionsFacade.pendingFor(ctx.orgId(), userId, Role.HR);
        blocks.add(block(
                "to-approve",
                "toApprove",
                "На согласование",
                "/actions?tab=pending",
                approvals.size(),
                approvals.stream().map(action -> actionItem(action, "warning", "Ждёт решения")).toList()));

        List<ActionsFacade.ActionBrief> overdue = actionsFacade.overdue(ctx.orgId());
        blocks.add(block(
                "overdue",
                "overdue",
                "Просрочено",
                "/actions?tab=overdue",
                overdue.size(),
                overdue.stream().map(action -> actionItem(action, "danger", "Просрочено")).toList()));

        List<HomeQueueDto.ItemDto> data = new ArrayList<>();
        SignalsFacade.CoverageSummary coverage = signalsFacade.coverage(ctx.orgId(), ids);
        if (coverage.insufficient() > 0) {
            data.add(item(
                    "warning",
                    "Не хватает данных у " + coverage.insufficient() + " сотрудников",
                    "Покрытие ниже порога " + coverage.minCoverage() + " из 7",
                    "/risk?coverage=insufficient",
                    badge("Данные", "warning"),
                    null));
        }
        Optional<SurveysFacade.RoundInfo> round = surveysFacade.openRound(ctx.orgId());
        if (round.isPresent()) {
            SurveysFacade.RoundInfo info = round.get();
            data.add(item(
                    "survey",
                    "Идёт пульс-опрос: ответили " + info.responses() + " из " + info.invited(),
                    "Отклик " + percent(info.responses(), info.invited()) + " · закрывается "
                            + LocalDate.ofInstant(info.closesAt(), ctx.zone()),
                    "/surveys/" + info.id(),
                    badge("Пульс", "info"),
                    null));
        } else {
            for (SurveysFacade.RoundInfo info : surveysFacade.recentRounds(ctx.orgId(), 1)) {
                data.add(item(
                        "survey",
                        "Последний пульс: отклик " + percent(info.responses(), info.invited()),
                        "Средний индекс " + (info.averageIndex() == null ? "—" : decimal(info.averageIndex(), 1)),
                        "/surveys/results?roundId=" + info.id(),
                        badge("Пульс", "info"),
                        null));
            }
        }
        // Статус последнего импорта — реальная строка, а не обещание на будущее (M6, FR-IMP-8).
        importsFacade.latest(ctx.orgId()).ifPresentOrElse(
                job -> data.add(importItem(job, ctx)),
                () -> data.add(item(
                        "import",
                        "Импортов ещё не было",
                        "Сотрудники, задачи и часы загружаются из CSV",
                        "/system/import",
                        badge("Импорт", "neutral"),
                        null)));
        blocks.add(block("data-and-surveys", "pulse", "Данные и опросы", "/system/import", data.size(), data));
        return blocks;
    }

    /** Строка «Данные и опросы» про импорт: статус, итоги и ссылка на отчёт (FR-IMP-2, FR-IMP-8). */
    private HomeQueueDto.ItemDto importItem(ImportsFacade.ImportJobSummary job, Ctx ctx) {
        String link = "/system/import?job=" + job.id();
        if ("DONE".equals(job.status())) {
            String tone = job.errors() > 0 ? "warning" : "success";
            return item(
                    "import",
                    "Импорт «" + job.entityTitle() + "»: создано " + job.created() + ", обновлено " + job.updated(),
                    "ошибок " + job.errors() + " · файл " + job.fileName(),
                    link,
                    badge(job.errors() > 0 ? "С ошибками" : "Завершён", tone),
                    job.finishedAt() == null ? null : LocalDate.ofInstant(job.finishedAt(), ctx.zone()).toString());
        }
        if ("FAILED".equals(job.status())) {
            return item(
                    "import",
                    "Импорт «" + job.entityTitle() + "» не выполнен",
                    "разберите отчёт об ошибках и загрузите файл снова",
                    link,
                    badge("Ошибка", "danger"),
                    null);
        }
        int progress = job.total() <= 0 ? 0 : Math.min(100, Math.round(
                (job.created() + job.updated() + job.skipped() + job.errors()) * 100f / job.total()));
        return item(
                "import",
                "Импорт «" + job.entityTitle() + "»: " + progress + "%",
                "файл " + job.fileName(),
                link,
                badge("QUEUED".equals(job.status()) ? "В очереди" : "Выполняется", "info"),
                null);
    }


    // ------------------------------------------------------------------ MANAGER

    private List<Block> manager(Ctx ctx, UUID userId) {
        List<UUID> team = new ArrayList<>(ctx.teamIds());
        Map<UUID, RiskFacade.RiskView> risk = latestRisk(ctx.orgId(), team);
        Set<UUID> withAction = actionsFacade.withActiveAction(ctx.orgId(), team);

        List<RiskFacade.RiskView> attention = risk.values().stream()
                .filter(view -> view.level() == RiskLevel.HIGH || view.level() == RiskLevel.MEDIUM)
                .filter(view -> !withAction.contains(view.employeeId()))
                .sorted(Comparator.comparing((RiskFacade.RiskView view) -> levelRank(view.level()))
                        .thenComparing(view -> view.score() == null ? -1 : view.score(), Comparator.reverseOrder()))
                .toList();

        List<Block> blocks = new ArrayList<>();
        blocks.add(block(
                "team-attention",
                "teamAttention",
                "Команда: внимание",
                "/risk?level=MEDIUM",
                attention.size(),
                attention.stream()
                        .map(view -> employeeItem(
                                ctx, view, view.level() == RiskLevel.HIGH ? "danger" : "warning"))
                        .toList()));

        List<ActionsFacade.ActionBrief> proposals = actionsFacade.proposedBy(ctx.orgId(), userId);
        blocks.add(block(
                "my-proposals",
                "toApprove",
                "Мои предложения",
                "/actions?mine=true",
                proposals.size(),
                proposals.stream()
                        .map(action -> actionItem(
                                action,
                                "APPROVED".equals(action.status()) ? "success" : "warning",
                                "APPROVED".equals(action.status()) ? "Утверждено" : "Ждёт решения"))
                        .toList()));

        List<HomeQueueDto.ItemDto> meetings = weekMeetings(ctx);
        blocks.add(block(
                "one-on-ones-week", "oneOnOnes", "1:1 на этой неделе", "/one-on-ones", meetings.size(), meetings));

        List<HomeQueueDto.ItemDto> rating = ratingItems(ctx);
        blocks.add(block("rating-needed", "rating", "Нужна оценка за месяц", "/ratings", rating.size(), rating));

        List<HomeQueueDto.ItemDto> tasks = taskItems(ctx, team);
        blocks.add(block("my-tasks", "myTasks", "Мои задачи", "/projects", tasks.size(), tasks));
        return blocks;
    }

    // ------------------------------------------------------------------ OWNER

    private List<Block> owner(Ctx ctx, UUID userId) {
        List<Block> blocks = new ArrayList<>();
        List<ActionsFacade.ActionBrief> approvals = actionsFacade.pendingFor(ctx.orgId(), userId, Role.OWNER);
        blocks.add(block(
                "to-approve",
                "toApprove",
                "На утверждение",
                "/actions?tab=pending",
                approvals.size(),
                approvals.stream().map(action -> actionItem(action, "warning", "Выше лимита HR")).toList()));

        ActionsFacade.BudgetSummary budget = actionsFacade.budgetSummary(ctx.orgId());
        List<HomeQueueDto.ItemDto> budgetItems = new ArrayList<>();
        budgetItems.add(item(
                "budget",
                "Остаток " + money(budget.remaining(), budget.currency()),
                "лимит " + money(budget.limit(), budget.currency()),
                "/system/budget",
                badge(budget.overBudget() ? "Сверх бюджета" : "В бюджете", budget.overBudget() ? "danger" : "success"),
                null));
        budgetItems.add(item(
                "budget",
                "Зарезервировано " + money(budget.reserved(), budget.currency()),
                "утверждённые премии",
                "/system/budget",
                badge("Резерв", "neutral"),
                null));
        budgetItems.add(item(
                "budget",
                "Израсходовано " + money(budget.spent(), budget.currency()),
                "выплаченные премии",
                "/system/budget",
                badge("Расход", "neutral"),
                null));
        blocks.add(block("budget", null, "Бюджет", "/system/budget", budgetItems.size(), budgetItems));

        List<UUID> ids = employeeIds(ctx.employees());
        Map<UUID, RiskFacade.RiskView> risk = latestRisk(ctx.orgId(), ids);
        long high = risk.values().stream().filter(view -> view.level() == RiskLevel.HIGH).count();
        BigDecimal cost = riskFacade.costUnderRisk(ctx.orgId(), ids);
        List<HomeQueueDto.ItemDto> picture = new ArrayList<>();
        picture.add(item(
                "metric",
                "Высокий уровень: " + high,
                "из " + ctx.employees().size() + " сотрудников",
                "/risk?level=HIGH",
                badge("Риск", "danger"),
                null));
        picture.add(item(
                "metric",
                "Стоимость под риском " + money(cost, ctx.currency()),
                "оценка по окладам в области видимости",
                "/risk",
                badge("Оценка", "neutral"),
                null));
        for (SurveysFacade.RoundInfo info : surveysFacade.recentRounds(ctx.orgId(), 1)) {
            picture.add(item(
                    "survey",
                    "Пульс: индекс " + (info.averageIndex() == null ? "—" : decimal(info.averageIndex(), 2)),
                    "отклик " + percent(info.responses(), info.invited()),
                    "/surveys/results?roundId=" + info.id(),
                    badge("Пульс", "info"),
                    null));
        }
        blocks.add(block("company-picture", null, "Картина компании", "/risk", picture.size(), picture));

        ActionsFacade.OutcomeBrief outcome = actionsFacade.outcomeBrief(ctx.orgId());
        List<HomeQueueDto.ItemDto> outcomes = new ArrayList<>();
        outcomes.add(item(
                "metric",
                "Эффективных мер: " + outcome.effective() + " из " + outcome.done(),
                "доля " + percent(Math.round(outcome.effectiveRate() * 100), 100),
                "/outcomes",
                badge("Эффект", "success"),
                null));
        outcomes.add(item(
                "metric",
                "Всего действий за 6 месяцев: " + outcome.total(),
                "включая предложенные и отклонённые",
                "/actions",
                badge("Действия", "neutral"),
                null));
        blocks.add(block("outcomes", null, "Результаты мер", "/outcomes", outcomes.size(), outcomes));
        return blocks;
    }

    // ------------------------------------------------------------------ EMPLOYEE

    private List<Block> employee(Ctx ctx) {
        List<Block> blocks = new ArrayList<>();
        List<HomeQueueDto.ItemDto> tasks = taskItems(ctx, ctx.employeeId() == null ? List.of() : List.of(ctx.employeeId()));
        blocks.add(block("my-tasks", "myTasks", "Мои задачи", "/projects", tasks.size(), tasks));

        List<HomeQueueDto.ItemDto> pulse = new ArrayList<>();
        surveysFacade.openRound(ctx.orgId()).ifPresent(round -> {
            boolean answered = surveysFacade.answered(ctx.orgId(), round.id(), ctx.employeeId());
            pulse.add(item(
                    "survey",
                    answered ? "Вы ответили на пульс-опрос" : "Ответьте на пульс-опрос",
                    "Это займёт меньше минуты · закрывается "
                            + LocalDate.ofInstant(round.closesAt(), ctx.zone()),
                    "/surveys/" + round.id(),
                    badge(answered ? "Готово" : "Нужен ответ", answered ? "success" : "warning"),
                    null));
        });
        blocks.add(block("pulse", "pulse", "Пульс-опрос", "/surveys", pulse.size(), pulse));

        List<HomeQueueDto.ItemDto> meetings = weekMeetings(ctx);
        blocks.add(block(
                "one-on-ones-week", "oneOnOnes", "1:1 на неделе", "/one-on-ones", meetings.size(), meetings));

        List<HomeQueueDto.ItemDto> hours = new ArrayList<>();
        BigDecimal logged = ctx.employeeId() == null
                ? BigDecimal.ZERO
                : signalsFacade.hoursOn(ctx.orgId(), ctx.employeeId(), ctx.today());
        if (logged.compareTo(BigDecimal.ZERO) <= 0) {
            hours.add(item(
                    "hours",
                    "Часы за сегодня не внесены",
                    "Норма " + decimal(orgFacade.workHoursPerDay(ctx.orgId()).doubleValue(), 1) + " ч",
                    "/time-entries?date=" + ctx.today(),
                    badge("Нужен ввод", "warning"),
                    null));
        }
        blocks.add(block("hours-today", null, "Часы за сегодня", "/time-entries", hours.size(), hours));

        List<HomeQueueDto.ItemDto> rewards = new ArrayList<>();
        if (ctx.employeeId() != null) {
            for (ActionsFacade.ActionBrief reward : actionsFacade.rewardsFor(ctx.orgId(), ctx.employeeId())) {
                rewards.add(item(
                        "reward",
                        reward.title(),
                        "DONE".equals(reward.status()) ? "Выплачено" : "Утверждено",
                        "/actions/" + reward.id(),
                        badge("Поощрение", "success"),
                        reward.amount() == null ? null : money(reward.amount(), ctx.currency())));
            }
        }
        blocks.add(block("my-rewards", null, "Мои поощрения", "/actions?mine=true", rewards.size(), rewards));
        return blocks;
    }

    // ------------------------------------------------------------------ KPI

    private List<HomeQueueDto.KpiDto> kpis(
            UUID organizationId, Role role, List<Block> blocks, UUID employeeId) {
        Ctx ctx = context(organizationId, employeeId, role);
        return switch (role) {
            case HR, OWNER -> {
                Map<UUID, RiskFacade.RiskView> risk = latestRisk(organizationId, employeeIds(ctx.employees()));
                long high = risk.values().stream().filter(view -> view.level() == RiskLevel.HIGH).count();
                ActionsFacade.DecisionStats decisions =
                        actionsFacade.decisionStats(organizationId, Instant.now().minusSeconds(7L * 24 * 3600));
                ActionsFacade.BudgetSummary budget = actionsFacade.budgetSummary(organizationId);
                yield List.of(
                        new HomeQueueDto.KpiDto(
                                "Высокий уровень сейчас",
                                String.valueOf(high),
                                "из " + ctx.employees().size() + " сотрудников"),
                        new HomeQueueDto.KpiDto(
                                "Решения за 7 дней",
                                decisions.created() == 0
                                        ? "—"
                                        : percent(decisions.decided(), decisions.created()),
                                "решено " + decisions.decided() + " из " + decisions.created()),
                        new HomeQueueDto.KpiDto(
                                "Остаток бюджета",
                                money(budget.remaining(), budget.currency()),
                                "лимит " + money(budget.limit(), budget.currency())));
            }
            case MANAGER -> List.of(
                    new HomeQueueDto.KpiDto(
                            "Команда: внимание",
                            String.valueOf(count(blocks, "team-attention")),
                            "из " + ctx.teamIds().size() + " в команде"),
                    new HomeQueueDto.KpiDto(
                            "Мои предложения",
                            String.valueOf(count(blocks, "my-proposals")),
                            "ждут решения или в работе"),
                    new HomeQueueDto.KpiDto(
                            "1:1 на неделе", String.valueOf(count(blocks, "one-on-ones-week")), "запланировано"));
            case EMPLOYEE -> List.of(
                    new HomeQueueDto.KpiDto(
                            "Задачи на неделе", String.valueOf(count(blocks, "my-tasks")), "со сроком до воскресенья"),
                    new HomeQueueDto.KpiDto(
                            "Часы за сегодня",
                            ctx.employeeId() == null
                                    ? "0"
                                    : decimal(signalsFacade
                                            .hoursOn(organizationId, ctx.employeeId(), ctx.today())
                                            .doubleValue(), 1),
                            "норма " + decimal(orgFacade.workHoursPerDay(organizationId).doubleValue(), 1) + " ч"),
                    new HomeQueueDto.KpiDto(
                            "1:1 на неделе", String.valueOf(count(blocks, "one-on-ones-week")), "запланировано"));
        };
    }

    // ------------------------------------------------------------------ построение элементов

    private HomeQueueDto.ItemDto employeeItem(Ctx ctx, RiskFacade.RiskView view, String tone) {
        Map<String, Double> features = view.features() == null ? Map.of() : view.features();
        String workload = features.get("workload_index") == null
                ? "—"
                : decimal(features.get("workload_index"), 2);
        String kpi = features.get("kpi_score") == null
                ? "—"
                : String.valueOf(Math.round(features.get("kpi_score")));
        String subtitle = "Нагрузка " + workload + " · KPI " + kpi + " · покрытие " + view.coverage() + " из 7";
        String name = Optional.ofNullable(ctx.byId().get(view.employeeId()))
                .map(OrgFacade.EmployeeInfo::fullName)
                .orElse("");
        return item(
                "employee",
                name,
                subtitle,
                "/people/" + view.employeeId() + "?tab=signals",
                badge(view.level().titleRu(), tone),
                view.score() == null ? null : view.score() + " балла");
    }

    private HomeQueueDto.ItemDto actionItem(ActionsFacade.ActionBrief action, String tone, String badgeLabel) {
        String subtitle = action.typeTitle()
                + (action.employeeName() == null || action.employeeName().isBlank()
                        ? ""
                        : " · " + action.employeeName());
        return item(
                "action",
                action.title(),
                subtitle,
                "/actions/" + action.id(),
                badge(badgeLabel, tone),
                action.dueDate() == null ? null : "срок " + action.dueDate());
    }

    private List<HomeQueueDto.ItemDto> weekMeetings(Ctx ctx) {
        if (ctx.employeeId() == null) {
            return List.of();
        }
        Instant from = ctx.weekStart();
        Instant to = from.plusSeconds(7L * 24 * 3600);
        List<HomeQueueDto.ItemDto> items = new ArrayList<>();
        for (OneOnOneFacade.MeetingInfo meeting :
                oneOnOneFacade.forEmployee(ctx.orgId(), ctx.employeeId(), from, to)) {
            if (!"PLANNED".equals(meeting.status())) {
                continue;
            }
            boolean organizer = ctx.employeeId().equals(meeting.organizerId());
            String title = organizer ? meeting.employeeName() : meeting.organizerName();
            items.add(item(
                    "meeting",
                    title,
                    meeting.topic() == null ? "Встреча 1:1" : meeting.topic(),
                    "/one-on-ones?highlight=" + meeting.id(),
                    badge("1:1", "info"),
                    LocalDate.ofInstant(meeting.scheduledAt(), ctx.zone()).toString()));
        }
        return items;
    }

    private List<HomeQueueDto.ItemDto> ratingItems(Ctx ctx) {
        if (ctx.employeeId() == null || ctx.today().getDayOfMonth() > RATING_DEADLINE_DAY) {
            return List.of();
        }
        YearMonth period = YearMonth.from(ctx.today()).minusMonths(1);
        List<HomeQueueDto.ItemDto> items = new ArrayList<>();
        for (UUID employeeId : signalsFacade.employeesNeedingRating(ctx.orgId(), ctx.employeeId(), period)) {
            String name = Optional.ofNullable(ctx.byId().get(employeeId))
                    .map(OrgFacade.EmployeeInfo::fullName)
                    .orElse("");
            items.add(item(
                    "rating",
                    name,
                    "Оценка за " + period,
                    "/ratings?period=" + period,
                    badge("Нужна оценка", "warning"),
                    null));
        }
        return items;
    }

    private List<HomeQueueDto.ItemDto> taskItems(Ctx ctx, List<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return List.of();
        }
        List<ProjectsFacade.TaskInfo> tasks = new ArrayList<>();
        if (employeeIds.size() == 1) {
            tasks.addAll(projectsFacade.openTasks(ctx.orgId(), employeeIds.get(0)));
        } else {
            tasks.addAll(projectsFacade.openTasksFor(ctx.orgId(), employeeIds));
        }
        LocalDate horizon = ctx.today().plusDays(7);
        List<HomeQueueDto.ItemDto> items = new ArrayList<>();
        tasks.stream()
                .filter(task -> task.dueDate() != null && !task.dueDate().isAfter(horizon))
                .sorted(Comparator.comparing(ProjectsFacade.TaskInfo::dueDate))
                .forEach(task -> {
                    boolean overdue = task.dueDate().isBefore(ctx.today());
                    String assignee = Optional.ofNullable(ctx.byId().get(task.assigneeId()))
                            .map(OrgFacade.EmployeeInfo::fullName)
                            .orElse("");
                    items.add(item(
                            "task",
                            task.title(),
                            (assignee.isEmpty() ? "" : assignee + " · ") + "срок " + task.dueDate(),
                            "/projects/" + task.projectId() + "?task=" + task.id(),
                            badge(overdue ? "Просрочено" : "Задача", overdue ? "danger" : "neutral"),
                            null));
                });
        return items;
    }

    // ------------------------------------------------------------------ контекст и мелочи

    private record Ctx(
            UUID orgId,
            UUID userId,
            UUID employeeId,
            Role role,
            ZoneId zone,
            LocalDate today,
            Instant weekStart,
            String currency,
            List<OrgFacade.EmployeeInfo> employees,
            Map<UUID, OrgFacade.EmployeeInfo> byId,
            List<UUID> teamIds) {}

    private Ctx context(UUID organizationId, UUID employeeId, Role role) {
        OrgFacade.OrgInfo organization = orgFacade.organization(organizationId);
        ZoneId zone = ZoneId.of(organization.timezone());
        LocalDate today = LocalDate.now(zone);
        Instant weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(zone)
                .toInstant();
        List<OrgFacade.EmployeeInfo> employees = orgFacade.activeEmployees(organizationId);
        Map<UUID, OrgFacade.EmployeeInfo> byId = new LinkedHashMap<>();
        for (OrgFacade.EmployeeInfo employee : employees) {
            byId.put(employee.id(), employee);
        }
        List<UUID> team = new ArrayList<>();
        if (role == Role.MANAGER && employeeId != null) {
            team.addAll(orgFacade.subordinateIds(organizationId, employeeId));
        } else if (role == Role.HR || role == Role.OWNER) {
            team.addAll(employeeIds(employees));
        }
        return new Ctx(
                organizationId,
                null,
                employeeId,
                role,
                zone,
                today,
                weekStart,
                organization.currency(),
                employees,
                byId,
                team);
    }

    private record Block(
            String id,
            String countKey,
            String title,
            String allTo,
            long count,
            List<HomeQueueDto.ItemDto> items) {}

    private Block block(
            String id, String countKey, String title, String allTo, long count, List<HomeQueueDto.ItemDto> items) {
        List<HomeQueueDto.ItemDto> limited = items.size() > LIMIT ? items.subList(0, LIMIT) : items;
        return new Block(id, countKey, title, allTo, count, List.copyOf(limited));
    }

    private static HomeQueueDto.ItemDto item(
            String kind,
            String title,
            String subtitle,
            String to,
            HomeQueueDto.BadgeDto badge,
            String meta) {
        return new HomeQueueDto.ItemDto(kind, title, subtitle, to, badge, meta);
    }

    private static HomeQueueDto.BadgeDto badge(String label, String tone) {
        return new HomeQueueDto.BadgeDto(label, tone);
    }

    private Map<UUID, RiskFacade.RiskView> latestRisk(UUID organizationId, List<UUID> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return riskFacade.latestFor(organizationId, employeeIds);
    }

    private static List<UUID> employeeIds(List<OrgFacade.EmployeeInfo> employees) {
        return employees.stream().map(OrgFacade.EmployeeInfo::id).toList();
    }

    private static int levelRank(RiskLevel level) {
        return switch (level) {
            case HIGH -> 0;
            case MEDIUM -> 1;
            case LOW -> 2;
            case NONE -> 3;
        };
    }

    private static long count(List<Block> blocks, String id) {
        return blocks.stream().filter(block -> block.id().equals(id)).mapToLong(Block::count).findFirst().orElse(0);
    }

    private static String decimal(double value, int scale) {
        return String.format(Locale.forLanguageTag("ru"), "%." + scale + "f", value).replace('\u00A0', ' ');
    }

    private static String money(BigDecimal value, String currency) {
        BigDecimal amount = value == null ? BigDecimal.ZERO : value;
        // Группировка разрядов как в интерфейсе: «1 377 487,12 KGS», а не «1377487.12 KGS».
        java.text.DecimalFormat format = new java.text.DecimalFormat(
                "#,##0.00", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.forLanguageTag("ru")));
        return format.format(amount) + " " + (currency == null ? "" : currency);
    }

    private static String percent(long part, long total) {
        if (total <= 0) {
            return "—";
        }
        return Math.round(part * 100.0 / total) + "%";
    }
}
