package com.keepsense.projects.domain;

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

/** Событие истории задачи (FR-PRJ-2, раздел 7.2). Пишется на каждое изменение, только добавление. */
@Getter
@Setter
@Entity
@Table(name = "task_event")
public class TaskEvent extends BaseEntity {

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private TaskEventType type;

    @Column(name = "from_value", length = 200)
    private String fromValue;

    @Column(name = "to_value", length = 200)
    private String toValue;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "at", nullable = false)
    private Instant at;
}
