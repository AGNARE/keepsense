package com.keepsense.signals.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Запись часов (FR-SIG-1). Один сотрудник — одна запись на дату и задачу
 * (уникальные индексы {@code time_entry_emp_date_task_uq} / {@code time_entry_emp_date_uq}).
 */
@Getter
@Setter
@Entity
@Table(name = "time_entry")
public class TimeEntry extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "date", nullable = false)
    private LocalDate date;

    @Column(nullable = false, precision = 4, scale = 1)
    private BigDecimal hours;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TimeEntrySource source = TimeEntrySource.MANUAL;

    @Column(name = "task_id")
    private UUID taskId;

    /**
     * Внешний ключ идемпотентности импорта CSV (FR-IMP-3): повторная загрузка обновляет запись, а не дублирует её.
     * Для записей, созданных в интерфейсе, остаётся {@code null}.
     */
    @Column(name = "external_id", length = 120)
    private String externalId;
}
