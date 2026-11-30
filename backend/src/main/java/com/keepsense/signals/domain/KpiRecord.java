package com.keepsense.signals.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * KPI за месяц (5.3, FR-SIG-4). {@code weights} хранит фактически применённые веса —
 * это нужно, чтобы объяснить перенормировку при отсутствии оценки руководителя.
 */
@Getter
@Setter
@Entity
@Table(name = "kpi_record")
public class KpiRecord extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(nullable = false)
    private LocalDate period;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal kpi;

    @Column(name = "on_time_rate", precision = 5, scale = 4)
    private BigDecimal onTimeRate;

    @Column(name = "reopen_rate", precision = 5, scale = 4)
    private BigDecimal reopenRate;

    @Column(name = "rating_norm", precision = 5, scale = 4)
    private BigDecimal ratingNorm;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "weights")
    private JsonNode weights;

    @Column(name = "manager_rating_missing", nullable = false)
    private boolean managerRatingMissing;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;
}
