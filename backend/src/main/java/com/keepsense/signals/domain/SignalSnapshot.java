package com.keepsense.signals.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Снимок признаков модели (FR-SIG-6, 5.1): значения, признаки «по факту» и покрытие 0–7.
 * Хранится по сотруднику и моменту расчёта; риск-модуль читает последний снимок.
 */
@Getter
@Setter
@Entity
@Table(name = "signal_snapshot")
public class SignalSnapshot extends BaseEntity {

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private JsonNode features;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private JsonNode measured;

    @Column(nullable = false)
    private short coverage;
}
