package com.keepsense.risk.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Снимок прогноза (FR-RSK-1): балл, уровень, признаки, факторы, версия модели, покрытие, источник. */
@Getter
@Setter
@Entity
@Table(name = "risk_snapshot")
public class RiskSnapshot extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    @Column
    private Short score;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RiskLevel level;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private JsonNode features;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column
    private JsonNode factors;

    @Column(nullable = false)
    private short coverage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RiskAlgorithm algorithm;

    @Column(name = "model_version", length = 60)
    private String modelVersion;

    @Column(name = "data_origin", length = 20)
    private String dataOrigin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RiskSource source;

    @Column(name = "feature_schema_version", nullable = false)
    private short featureSchemaVersion = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger", nullable = false, length = 20)
    private RiskTrigger trigger;
}
