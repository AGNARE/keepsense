package com.keepsense.org.domain;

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

/** Сотрудник в оргструктуре (FR-ORG-2). Может не иметь учётной записи. */
@Getter
@Setter
@Entity
@Table(name = "employee")
public class Employee extends BaseEntity {

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(length = 200)
    private String email;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(length = 200)
    private String position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Grade grade = Grade.MIDDLE;

    @Column(name = "manager_id")
    private UUID managerId;

    @Column(name = "hire_date")
    private LocalDate hireDate;

    @Column(precision = 14, scale = 2)
    private BigDecimal salary;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmployeeStatus status = EmployeeStatus.ACTIVE;

    @Column(name = "external_id", length = 120)
    private String externalId;

    @Column(name = "left_at")
    private LocalDate leftAt;

    public boolean isActive() {
        return status == EmployeeStatus.ACTIVE;
    }
}
