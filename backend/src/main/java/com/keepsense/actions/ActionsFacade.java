package com.keepsense.actions;

import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code actions} (правило 2 раздела 6.3).
 *
 * <p>Кроме счётчиков для радара, отдаёт краткие карточки действий для «Моей очереди» (FR-HOME-1): очередь состоит
 * из конкретных сущностей со ссылками, а не из статистики.
 */
public interface ActionsFacade {

    /** Сотрудники из набора, у которых есть действие в статусе PROPOSED или APPROVED (FR-RSK-4). */
    Set<UUID> withActiveAction(UUID organizationId, Collection<UUID> employeeIds);

    long countProposed(UUID organizationId);

    long countOverdue(UUID organizationId);

    long countActiveForEmployee(UUID organizationId, UUID employeeId);

    boolean hasExit(UUID organizationId, UUID employeeId);

    /** Краткая карточка действия для очереди: только то, что нужно строке списка. */
    record ActionBrief(
            UUID id,
            UUID employeeId,
            String employeeName,
            String title,
            String type,
            String typeTitle,
            String status,
            LocalDate dueDate,
            BigDecimal amount,
            UUID proposedBy,
            UUID responsibleId,
            Instant createdAt,
            Instant doneAt,
            String outcome,
            boolean overBudget) {}

    /** Действия, которые должен решить именно этот пользователь (блок «На согласование»). */
    List<ActionBrief> pendingFor(UUID organizationId, UUID actorUserId, Role actorRole);

    /** Утверждённые действия с просроченным сроком (блок «Просрочено»). */
    List<ActionBrief> overdue(UUID organizationId);

    /** Предложения пользователя в статусах PROPOSED/APPROVED (блок «Мои предложения»). */
    List<ActionBrief> proposedBy(UUID organizationId, UUID userId);

    /** Премии сотрудника в статусах APPROVED/DONE (блок «Мои поощрения», FR-ACT-11). */
    List<ActionBrief> rewardsFor(UUID organizationId, UUID employeeId);

    /** Сводка бюджета организации (FR-BUD-2) — для полосы KPI и блока «Бюджет». */
    record BudgetSummary(
            BigDecimal limit, BigDecimal reserved, BigDecimal spent, BigDecimal remaining, String currency, boolean overBudget) {}

    BudgetSummary budgetSummary(UUID organizationId);

    /** Краткая сводка результатов мер (FR-OUT-3) для блока «Результаты мер». */
    record OutcomeBrief(long total, long done, long effective, double effectiveRate, String disclaimer) {}

    OutcomeBrief outcomeBrief(UUID organizationId);

    /** Эффективность по типу действия (FR-OUT-3, MET-BIZ-1/2). */
    record TypeOutcome(
            String type,
            String typeTitle,
            long total,
            long done,
            long effective,
            double effectiveRate,
            Double avgRiskDelta30,
            Double avgRiskDelta60,
            Double avgRiskDelta90) {}

    /** Группа сравнения «меры были / не было» (5.10, MET-BIZ-3). */
    record GroupOutcome(String group, String title, long size, Double retention6m, Double retention12m) {}

    /** Качество модели: доля ушедших с HIGH за 90 дней до ухода (MET-BIZ-5). */
    record ModelQualityOutcome(
            long exits, long exitsWithHigh90d, Double highBeforeExitRate, long actionsWithFollowup, Double avgRiskDelta90) {}

    /** Полная сводка результатов мер — источник бизнес-метрик (D-101). */
    record OutcomeStats(
            List<TypeOutcome> byType,
            List<GroupOutcome> comparison,
            ModelQualityOutcome modelQuality,
            String disclaimer) {}

    OutcomeStats outcomeStats(UUID organizationId);

    /** То же за указанное число месяцев — окно метрик {@code ?from&to} (D-101). */
    OutcomeStats outcomeStats(UUID organizationId, int periodMonths);

    /** Сколько действий создано и решено с момента {@code from} — KPI «доля решений за 7 дней». */
    record DecisionStats(long created, long decided) {}

    DecisionStats decisionStats(UUID organizationId, java.time.Instant from);

    /** Время первого действия — знаменатель time-to-first-action (MET-PROD-3). */
    java.util.Optional<java.time.Instant> firstActionAt(UUID organizationId);

    /** Все действия организации за всё время — знаменатель MET-PROD-2. */
    long totalActions(UUID organizationId);
}
