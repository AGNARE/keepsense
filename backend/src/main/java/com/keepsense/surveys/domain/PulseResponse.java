package com.keepsense.surveys.domain;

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
 * Ответ сотрудника на раунд (FR-SRV-3): один раз за раунд, можно сохранить черновик, после отправки — нельзя.
 *
 * <p>{@code answers} — объект {@code {"q1":4,…}}: агрегатам и признаку satisfaction удобнее карта, чем массив.
 */
@Getter
@Setter
@Entity
@Table(name = "pulse_response")
public class PulseResponse extends BaseEntity {

    @Column(name = "round_id", nullable = false)
    private UUID roundId;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "answers", nullable = false)
    private JsonNode answers;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "draft", nullable = false)
    private boolean draft;
}
