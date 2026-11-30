package com.keepsense.reco.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Актуальная рекомендация сотрудника (7.5). Пересчитывается вместе с риском. */
@Getter
@Setter
@Entity
@Table(name = "recommendation")
public class Recommendation extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RecoSegment segment;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private JsonNode suggested;

    @Column(name = "risk_snapshot_id")
    private UUID riskSnapshotId;

    @Column(precision = 5, scale = 2)
    private BigDecimal kpi;

    @Column(name = "is_current", nullable = false)
    private boolean current = true;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt = Instant.now();
}
