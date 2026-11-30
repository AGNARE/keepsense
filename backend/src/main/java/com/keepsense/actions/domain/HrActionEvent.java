package com.keepsense.actions.domain;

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

/** Запись журнала действия (FR-ACT-12): кто, что, когда, из какого статуса в какой. */
@Getter
@Setter
@Entity
@Table(name = "hr_action_event")
public class HrActionEvent extends BaseEntity {

    @Column(name = "action_id", nullable = false)
    private UUID actionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 40)
    private ActionEventType type;

    @Column(name = "actor_id")
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private ActionStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", length = 20)
    private ActionStatus toStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    private JsonNode payload;

    @Column(name = "at", nullable = false)
    private Instant at;
}