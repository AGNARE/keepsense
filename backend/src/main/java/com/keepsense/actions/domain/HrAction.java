package com.keepsense.actions.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Действие HR (ТЗ 4.8, 7.6): мера удержания или премия с основанием, решением и итогом. */
@Getter
@Setter
@Entity
@Table(name = "hr_action")
public class HrAction extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private ActionType type;

    @Column(name = "measure_type_id")
    private UUID measureTypeId;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "description", nullable = false, length = 4000)
    private String description;

    @Column(name = "proposed_by", nullable = false)
    private UUID proposedBy;

    @Column(name = "responsible_id")
    private UUID responsibleId;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reward_level", length = 1)
    private RewardLevel rewardLevel;

    @Column(name = "amount", precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", length = 3)
    private String currency;

    /** Снимок основания: балл и уровень риска, KPI, покрытие, алгоритм, дата (FR-ACT-2). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "basis")
    private JsonNode basis;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ActionStatus status = ActionStatus.PROPOSED;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_comment", length = 2000)
    private String decisionComment;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", length = 20)
    private ActionOutcome outcome;

    @Column(name = "outcome_comment", length = 2000)
    private String outcomeComment;

    @Column(name = "done_at")
    private Instant doneAt;

    @Column(name = "over_budget", nullable = false)
    private boolean overBudget;

    @Column(name = "self_approved", nullable = false)
    private boolean selfApproved;

    @Column(name = "budget_id")
    private UUID budgetId;

    /** Просрочено: утверждено, срок прошёл, работа не закрыта (FR-ACT-9, вкладка «Просроченные»). */
    public boolean isOverdue(LocalDate today) {
        return status == ActionStatus.APPROVED && dueDate != null && dueDate.isBefore(today);
    }
}