package com.keepsense.risk.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Материализованная ссылка на последний снимок для быстрого радара (7.5). */
@Getter
@Setter
@Entity
@Table(name = "risk_current")
public class RiskCurrent {

    @Id
    @Column(name = "employee_id", nullable = false, updatable = false)
    private UUID employeeId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RiskLevel level;

    @Column
    private Short score;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
