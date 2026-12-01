package com.keepsense.signals.domain;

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

/**
 * Отсутствие сотрудника (FR-SIG-3): диапазон дат и тип, без причин и диагнозов.
 * Уменьшает ёмкость (5.2) и исключает часы из переработок (5.4).
 */
@Getter
@Setter
@Entity
@Table(name = "absence")
public class Absence extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "date_from", nullable = false)
    private LocalDate dateFrom;

    @Column(name = "date_to", nullable = false)
    private LocalDate dateTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AbsenceType type;

    /** Внешний ключ идемпотентности импорта CSV (FR-IMP-3). */
    @Column(name = "external_id", length = 120)
    private String externalId;

    public boolean covers(LocalDate date) {
        return !date.isBefore(dateFrom) && !date.isAfter(dateTo);
    }
}
