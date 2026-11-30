package com.keepsense.actions.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Факт ухода сотрудника (FR-OUT-1). Используется только для метрик и обучения модели (FR-OUT-2). */
@Getter
@Setter
@Entity
@Table(name = "exit_event")
public class ExitEvent extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "left_at", nullable = false)
    private LocalDate leftAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private ExitType type;

    @Column(name = "reason_category", length = 60)
    private String reasonCategory;

    @Column(name = "comment", length = 2000)
    private String comment;

    /** Уровень риска за 90 дней до ухода — для оценки качества модели (FR-OUT-3). */
    @Column(name = "risk_level_90d_before", length = 10)
    private String riskLevel90dBefore;
}