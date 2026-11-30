package com.keepsense.signals.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Оценка руководителя за месяц (FR-SIG-4): 1–5, период — первое число месяца. */
@Getter
@Setter
@Entity
@Table(name = "manager_rating")
public class ManagerRating extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "rated_by", nullable = false)
    private UUID ratedBy;

    @Column(nullable = false)
    private LocalDate period;

    @Column(nullable = false)
    private short rating;

    @Column(length = 1000)
    private String comment;
}
