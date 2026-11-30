package com.keepsense.actions.repo;

import com.keepsense.actions.domain.ActionEventType;
import com.keepsense.actions.domain.HrActionEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HrActionEventRepository extends JpaRepository<HrActionEvent, UUID> {

    List<HrActionEvent> findByActionIdOrderByAtAsc(UUID actionId);

    /** Дедупликация напоминаний SLA: одно уведомление этого типа в сутки (FR-ACT-9). */
    boolean existsByActionIdAndTypeAndAtAfter(UUID actionId, ActionEventType type, Instant after);

    List<HrActionEvent> findByOrganizationIdAndActionIdInOrderByAtAsc(
            UUID organizationId, List<UUID> actionIds);
}