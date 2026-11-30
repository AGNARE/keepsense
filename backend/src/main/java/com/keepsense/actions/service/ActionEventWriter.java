package com.keepsense.actions.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.actions.domain.ActionEventType;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.HrActionEvent;
import com.keepsense.actions.repo.HrActionEventRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Единая запись журнала действия (FR-ACT-12): кто, что, когда, из какого статуса в какой. */
@Component
public class ActionEventWriter {

    private final HrActionEventRepository repository;
    private final ObjectMapper objectMapper;

    public ActionEventWriter(HrActionEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public HrActionEvent write(
            HrAction action,
            ActionEventType type,
            UUID actorId,
            ActionStatus from,
            ActionStatus to,
            Map<String, Object> payload) {
        return write(action, type, actorId, from, to, payload, Instant.now());
    }

    /** Запись с явным моментом: планировщики пишут событие на момент проверки, а не на «сейчас» процесса. */
    public HrActionEvent write(
            HrAction action,
            ActionEventType type,
            UUID actorId,
            ActionStatus from,
            ActionStatus to,
            Map<String, Object> payload,
            Instant at) {
        HrActionEvent event = new HrActionEvent();
        event.setOrganizationId(action.getOrganizationId());
        event.setActionId(action.getId());
        event.setType(type);
        event.setActorId(actorId);
        event.setFromStatus(from);
        event.setToStatus(to);
        event.setAt(at);
        if (payload != null && !payload.isEmpty()) {
            event.setPayload(objectMapper.valueToTree(payload));
        }
        return repository.save(event);
    }
}