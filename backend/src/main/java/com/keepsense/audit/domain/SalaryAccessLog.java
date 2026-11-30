package com.keepsense.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Журнал обращений к окладам (раздел 3.5). */
@Getter
@Setter
@Entity
@Table(name = "salary_access_log")
public class SalaryAccessLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "at", nullable = false)
    private Instant at = Instant.now();

    @Column(name = "actor_id", nullable = false)
    private UUID actorId;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "screen", length = 100)
    private String screen;
}
