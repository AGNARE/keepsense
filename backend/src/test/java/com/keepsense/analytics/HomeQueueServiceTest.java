package com.keepsense.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.keepsense.actions.ActionsFacade;
import com.keepsense.analytics.api.HomeQueueDto;
import com.keepsense.analytics.service.HomeQueueService;
import com.keepsense.imports.ImportsFacade;
import com.keepsense.oneonone.OneOnOneFacade;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.risk.RiskFacade;
import com.keepsense.risk.domain.RiskAlgorithm;
import com.keepsense.risk.domain.RiskLevel;
import com.keepsense.risk.domain.RiskSource;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Role;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.surveys.SurveysFacade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Состав блоков «Моей очереди» и совпадение счётчиков с размерами блоков (FR-HOME-1, FR-HOME-2, ТЗ 10.5).
 *
 * <p>Проверка без БД: сервис — единственный источник и блоков, и счётчиков {@code /me}, поэтому равенство
 * достигается конструктивно, а тест фиксирует соответствие ключей.
 */
class HomeQueueServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID MANAGER = UUID.randomUUID();
    private static final UUID MANAGER_USER = UUID.randomUUID();
    private static final UUID SUBORDINATE = UUID.randomUUID();

    private final OrgFacade orgFacade = mock(OrgFacade.class);
    private final RiskFacade riskFacade = mock(RiskFacade.class);
    private final SignalsFacade signalsFacade = mock(SignalsFacade.class);
    private final ActionsFacade actionsFacade = mock(ActionsFacade.class);
    private final ProjectsFacade projectsFacade = mock(ProjectsFacade.class);
    private final SurveysFacade surveysFacade = mock(SurveysFacade.class);
    private final OneOnOneFacade oneOnOneFacade = mock(OneOnOneFacade.class);
    private final ImportsFacade importsFacade = mock(ImportsFacade.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);

    private HomeQueueService service() {
        return new HomeQueueService(
                orgFacade,
                riskFacade,
                signalsFacade,
                actionsFacade,
                projectsFacade,
                surveysFacade,
                oneOnOneFacade,
                importsFacade,
                currentUserProvider);
    }

    @BeforeEach
    void setUp() {
        when(orgFacade.organization(ORG)).thenReturn(new OrgFacade.OrgInfo(
                ORG, "Демо", "KGS", "UTC", (short) 62, new BigDecimal("8.00"), Instant.now()));
        when(orgFacade.activeEmployees(ORG))
                .thenReturn(List.of(employee(MANAGER, "Руководитель"), employee(SUBORDINATE, "Сотрудник")));
        when(orgFacade.subordinateIds(ORG, MANAGER)).thenReturn(Set.of(SUBORDINATE));
        when(orgFacade.workHoursPerDay(ORG)).thenReturn(new BigDecimal("8.00"));
        when(orgFacade.employeesByIds(any(), any()))
                .thenReturn(List.of(employee(MANAGER, "Руководитель"), employee(SUBORDINATE, "Сотрудник")));

        when(riskFacade.latestFor(any(), any())).thenReturn(Map.of(SUBORDINATE, highRisk()));
        when(riskFacade.costUnderRisk(any(), any())).thenReturn(new BigDecimal("120000.00"));
        when(signalsFacade.coverage(any(), any())).thenReturn(new SignalsFacade.CoverageSummary(2, 2, 1, 1, 3.5, 4));
        when(signalsFacade.employeesNeedingRating(any(), any(), any())).thenReturn(List.of());
        when(signalsFacade.hoursOn(any(), any(), any())).thenReturn(BigDecimal.ZERO);

        when(actionsFacade.withActiveAction(any(), any())).thenReturn(Set.of());
        when(actionsFacade.pendingFor(any(), any(), any())).thenReturn(List.of());
        when(actionsFacade.overdue(any())).thenReturn(List.of());
        when(actionsFacade.proposedBy(any(), any())).thenReturn(List.of());
        when(actionsFacade.rewardsFor(any(), any())).thenReturn(List.of());
        when(actionsFacade.budgetSummary(any())).thenReturn(new ActionsFacade.BudgetSummary(
                new BigDecimal("100000.00"),
                new BigDecimal("20000.00"),
                new BigDecimal("10000.00"),
                new BigDecimal("70000.00"),
                "KGS",
                false));
        when(actionsFacade.outcomeBrief(any())).thenReturn(new ActionsFacade.OutcomeBrief(10, 6, 4, 0.667, "оговорка"));
        when(actionsFacade.decisionStats(any(), any())).thenReturn(new ActionsFacade.DecisionStats(4, 3));
        when(actionsFacade.firstActionAt(any())).thenReturn(Optional.empty());
        when(actionsFacade.totalActions(any())).thenReturn(0L);

        when(surveysFacade.openRound(any())).thenReturn(Optional.empty());
        when(surveysFacade.recentRounds(any(), anyInt())).thenReturn(List.of());
        when(surveysFacade.answered(any(), any(), any())).thenReturn(false);

        when(oneOnOneFacade.forEmployee(any(), any(), any(), any())).thenReturn(List.of());
        when(oneOnOneFacade.forVisibleEmployees(any(), any(), any(), any())).thenReturn(List.of());
        when(importsFacade.latest(any())).thenReturn(Optional.empty());
        when(projectsFacade.openTasks(any(), any())).thenReturn(List.of());
        when(projectsFacade.openTasksFor(any(), any())).thenReturn(List.of());
    }

    private OrgFacade.EmployeeInfo employee(UUID id, String name) {
        return new OrgFacade.EmployeeInfo(
                id,
                ORG,
                name,
                id.toString().substring(0, 8) + "@test",
                null,
                "Инженер",
                Grade.MIDDLE,
                null,
                LocalDate.now().minusMonths(12),
                new BigDecimal("60000.00"),
                EmployeeStatus.ACTIVE,
                null);
    }

    private RiskFacade.RiskView highRisk() {
        Map<String, Double> features = new LinkedHashMap<>();
        features.put("workload_index", 1.18);
        features.put("kpi_score", 76.0);
        return new RiskFacade.RiskView(
                SUBORDINATE,
                UUID.randomUUID(),
                Instant.now(),
                72,
                RiskLevel.HIGH,
                features,
                Map.of("workload_index", true, "kpi_score", true),
                List.of(),
                5,
                RiskAlgorithm.LOGREG,
                "v1",
                "ml",
                RiskSource.ML,
                RiskTrigger.EVENT,
                4);
    }

    private void principal(UUID userId, UUID employeeId, Role role) {
        when(currentUserProvider.require())
                .thenReturn(new AuthPrincipal(userId, employeeId, ORG, "user@test", "Пользователь", role));
    }

    @Test
    @DisplayName("Очередь руководителя: пять блоков в порядке ТЗ 10.5 (FR-HOME-1)")
    void managerBlocks() {
        principal(MANAGER_USER, MANAGER, Role.MANAGER);

        HomeQueueDto queue = service().queue();

        assertThat(queue.role()).isEqualTo("MANAGER");
        assertThat(queue.blocks()).extracting(HomeQueueDto.BlockDto::id)
                .containsExactly("team-attention", "my-proposals", "one-on-ones-week", "rating-needed", "my-tasks");
        assertThat(queue.kpis()).hasSize(3);
        HomeQueueDto.BlockDto attention = queue.blocks().get(0);
        assertThat(attention.count()).isEqualTo(1);
        assertThat(attention.items()).hasSize(1);
        assertThat(attention.items().get(0).title()).isEqualTo("Сотрудник");
        assertThat(attention.items().get(0).to()).isEqualTo("/people/" + SUBORDINATE + "?tab=signals");
        assertThat(attention.items().get(0).badge().tone()).isEqualTo("danger");
        assertThat(attention.items().get(0).subtitle()).contains("Нагрузка 1,18").contains("KPI 76");
    }

    @Test
    @DisplayName("Счётчики /me равны размерам блоков (FR-HOME-2)")
    void countersMatchBlocks_FR_HOME_2() {
        principal(MANAGER_USER, MANAGER, Role.MANAGER);
        HomeQueueService service = service();

        HomeQueueDto queue = service.queue();
        Map<String, Long> counts = service.counts(ORG, MANAGER_USER, MANAGER, Role.MANAGER);

        Map<String, Long> expected = new LinkedHashMap<>();
        for (String key : HomeQueueService.COUNT_KEYS) {
            expected.put(key, 0L);
        }
        expected.put("teamAttention", 1L);
        for (String key : HomeQueueService.COUNT_KEYS) {
            assertThat(counts.get(key)).as(key).isEqualTo(expected.get(key));
        }
        assertThat(queue.blocks().get(0).count()).isEqualTo(counts.get("teamAttention"));
    }

    @Test
    @DisplayName("Очередь сотрудника: задачи, пульс, 1:1, часы и поощрения (ТЗ 10.5)")
    void employeeBlocks() {
        principal(SUBORDINATE, SUBORDINATE, Role.EMPLOYEE);

        HomeQueueDto queue = service().queue();

        assertThat(queue.blocks()).extracting(HomeQueueDto.BlockDto::id)
                .containsExactly("my-tasks", "pulse", "one-on-ones-week", "hours-today", "my-rewards");
        assertThat(queue.blocks().get(3).items()).hasSize(1);
        assertThat(queue.blocks().get(3).items().get(0).title()).contains("Часы за сегодня не внесены");
    }

    @Test
    @DisplayName("Пустой блок отдаётся с пустым списком, а не исчезает (FR-HOME-3)")
    void emptyBlockKeepsShape_FR_HOME_3() {
        principal(MANAGER_USER, MANAGER, Role.MANAGER);

        HomeQueueDto queue = service().queue();

        for (HomeQueueDto.BlockDto block : queue.blocks()) {
            assertThat(block.items()).isNotNull();
            assertThat(block.count()).isGreaterThanOrEqualTo(block.items().size());
            assertThat(block.allTo()).startsWith("/");
        }
    }

    @Test
    @DisplayName("HR: блок «Данные и опросы» показывает реальный статус последнего импорта (FR-IMP-8)")
    void hrDataBlockShowsLatestImport() {
        principal(MANAGER_USER, MANAGER, Role.HR);
        when(importsFacade.latest(ORG))
                .thenReturn(Optional.of(new ImportsFacade.ImportJobSummary(
                        UUID.randomUUID(),
                        "employees",
                        "Сотрудники",
                        "employees.csv",
                        "DONE",
                        3,
                        2,
                        0,
                        0,
                        1,
                        Instant.now(),
                        Instant.now())));

        HomeQueueDto queue = service().queue();
        HomeQueueDto.BlockDto block = queue.blocks().stream()
                .filter(candidate -> "data-and-surveys".equals(candidate.id()))
                .findFirst()
                .orElseThrow();

        assertThat(block.items())
                .anyMatch(item -> "import".equals(item.kind())
                        && item.title().contains("Импорт «Сотрудники»: создано 2, обновлено 0"));
        assertThat(block.count()).isEqualTo(block.items().size());
    }
}

