package com.keepsense.actions.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Последующая оценка риска через 30/60/90 дней после DONE (FR-ACT-8, 5.10). */
@Getter
@Setter
@Entity
@Table(name = "action_followup")
public class ActionFollowup extends BaseEntity {

    @Column(name = "action_id", nullable = false)
    private UUID actionId;

    @Column(name = "days", nullable = false)
    private short days;

    @Column(name = "risk_snapshot_id")
    private UUID riskSnapshotId;

    @Column(name = "score_delta")
    private Short scoreDelta;
}