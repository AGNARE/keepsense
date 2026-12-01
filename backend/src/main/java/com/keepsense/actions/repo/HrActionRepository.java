package com.keepsense.actions.repo;

import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.HrAction;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HrActionRepository extends JpaRepository<HrAction, UUID> {

    Optional<HrAction> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Список действий с фильтрами (FR-ACT-10) и областью видимости (FR-ACT-11).
     *
     * <p>Флаги вместо {@code null}-значений: JPQL не умеет «пропустить условие», а пустой {@code IN} ломает SQL,
     * поэтому сервис всегда передаёт непустые наборы и явные булевы переключатели.
     */
    @Query("""
            select a from HrAction a
            where a.organizationId = :orgId
              and (:restricted = false or a.employeeId in :visibleIds)
              and (:employeeId is null or a.employeeId = :employeeId)
              and (:responsibleId is null or a.responsibleId = :responsibleId)
              and (:type is null or a.type = :type)
              and (:anyStatus = true or a.status in :statuses)
              and (:mine = false or a.proposedBy = :userId or a.responsibleId = :myEmployeeId)
              and (:employeeView = false or (a.type = :bonusType and a.status in :bonusStatuses))
              and (:overdue = false or (a.status = :approvedStatus and a.dueDate is not null and a.dueDate < :today))
            """)
    Page<HrAction> search(
            @Param("orgId") UUID organizationId,
            @Param("restricted") boolean restricted,
            @Param("visibleIds") Collection<UUID> visibleIds,
            @Param("employeeId") UUID employeeId,
            @Param("responsibleId") UUID responsibleId,
            @Param("type") ActionType type,
            @Param("anyStatus") boolean anyStatus,
            @Param("statuses") Collection<ActionStatus> statuses,
            @Param("mine") boolean mine,
            @Param("userId") UUID userId,
            @Param("myEmployeeId") UUID myEmployeeId,
            @Param("employeeView") boolean employeeView,
            @Param("bonusType") ActionType bonusType,
            @Param("bonusStatuses") Collection<ActionStatus> bonusStatuses,
            @Param("overdue") boolean overdue,
            @Param("approvedStatus") ActionStatus approvedStatus,
            @Param("today") LocalDate today,
            Pageable pageable);

    List<HrAction> findByOrganizationIdAndEmployeeIdAndStatusIn(
            UUID organizationId, UUID employeeId, Collection<ActionStatus> statuses);

    List<HrAction> findByOrganizationIdAndStatus(UUID organizationId, ActionStatus status);

    List<HrAction> findByOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
            UUID organizationId, Instant from);

    List<HrAction> findByOrganizationIdAndStatusAndDoneAtIsNotNull(UUID organizationId, ActionStatus status);

    List<HrAction> findByOrganizationIdAndStatusAndDoneAtGreaterThanEqual(
            UUID organizationId, ActionStatus status, Instant from);

    /** «Мои предложения» в очереди (FR-HOME-1). */
    List<HrAction> findByOrganizationIdAndProposedByAndStatusIn(
            UUID organizationId, UUID proposedBy, Collection<ActionStatus> statuses);

    /** «Мои поощрения» сотрудника (FR-ACT-11). */
    List<HrAction> findByOrganizationIdAndEmployeeIdAndTypeAndStatusIn(
            UUID organizationId, UUID employeeId, ActionType type, Collection<ActionStatus> statuses);

    boolean existsByOrganizationIdAndEmployeeIdAndTypeAndStatusIn(
            UUID organizationId, UUID employeeId, ActionType type, Collection<ActionStatus> statuses);

    boolean existsByOrganizationIdAndEmployeeIdAndTypeAndMeasureTypeIdAndStatusIn(
            UUID organizationId,
            UUID employeeId,
            ActionType type,
            UUID measureTypeId,
            Collection<ActionStatus> statuses);

    long countByOrganizationIdAndStatus(UUID organizationId, ActionStatus status);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndCreatedAtGreaterThanEqual(UUID organizationId, Instant from);

    long countByOrganizationIdAndDecidedAtGreaterThanEqual(UUID organizationId, Instant from);

    Optional<HrAction> findFirstByOrganizationIdOrderByCreatedAtAsc(UUID organizationId);

    long countByOrganizationIdAndStatusAndDueDateBefore(
            UUID organizationId, ActionStatus status, LocalDate date);

    /** Сотрудники с активными действиями — для радара рисков (FR-RSK-4). */
    @Query("""
            select distinct a.employeeId from HrAction a
            where a.organizationId = :orgId
              and a.status in :statuses
              and a.employeeId in :employeeIds
            """)
    List<UUID> findEmployeeIdsWithStatusIn(
            @Param("orgId") UUID organizationId,
            @Param("statuses") Collection<ActionStatus> statuses,
            @Param("employeeIds") Collection<UUID> employeeIds);

    /** Расход и резерв бюджета одним запросом: группировка по бюджету и статусу (FR-BUD-2). */
    @Query("""
            select a.budgetId as budgetId, a.status as status, sum(a.amount) as total
            from HrAction a
            where a.organizationId = :orgId
              and a.budgetId is not null
              and a.status in :statuses
            group by a.budgetId, a.status
            """)
    List<BudgetUsage> budgetUsage(
            @Param("orgId") UUID organizationId, @Param("statuses") Collection<ActionStatus> statuses);

    /** Сумма по одному бюджету и статусу — точный остаток без выборки всех действий. */
    @Query("""
            select sum(a.amount) from HrAction a
            where a.budgetId = :budgetId
              and a.status = :status
            """)
    BigDecimal sumByBudgetAndStatus(
            @Param("budgetId") UUID budgetId, @Param("status") ActionStatus status);

    interface BudgetUsage {

        UUID getBudgetId();

        ActionStatus getStatus();

        BigDecimal getTotal();
    }
}