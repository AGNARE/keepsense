package com.keepsense.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Публичный интерфейс модуля {@code audit}. */
public interface AuditFacade {

    void record(
            UUID organizationId,
            UUID actorUserId,
            AuditEventType type,
            String objectType,
            String objectId,
            Map<String, Object> details);

    void recordSalaryView(UUID organizationId, UUID actorUserId, UUID employeeId, String screen);

    record AuditEntry(
            UUID id,
            Instant at,
            UUID actorId,
            String actorName,
            String eventType,
            String objectType,
            String objectId,
            Map<String, Object> details,
            String ip) {}

    Page<AuditEntry> search(
            UUID organizationId, String eventType, UUID actorId, String objectType, Instant from, Instant to, Pageable pageable);
}
