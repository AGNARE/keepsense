package com.keepsense.audit.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.audit.domain.AuditLog;
import com.keepsense.audit.domain.SalaryAccessLog;
import com.keepsense.audit.repo.AuditLogRepository;
import com.keepsense.audit.repo.SalaryAccessLogRepository;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Запись аудита. Пишется в отдельной транзакции, чтобы не терять факт действия при откате бизнес-операции. */
@Service
public class AuditService implements AuditFacade {

    private final AuditLogRepository auditLogRepository;
    private final SalaryAccessLogRepository salaryAccessLogRepository;

    public AuditService(AuditLogRepository auditLogRepository, SalaryAccessLogRepository salaryAccessLogRepository) {
        this.auditLogRepository = auditLogRepository;
        this.salaryAccessLogRepository = salaryAccessLogRepository;
    }

    @Override
    public void record(
            UUID organizationId,
            UUID actorUserId,
            AuditEventType type,
            String objectType,
            String objectId,
            Map<String, Object> details) {
        AuditLog log = new AuditLog();
        log.setOrganizationId(organizationId);
        log.setActorId(actorUserId);
        log.setEventType(type.name());
        log.setObjectType(objectType);
        log.setObjectId(objectId);
        log.setDetails(details);
        log.setAt(Instant.now());
        auditLogRepository.save(log);
    }

    @Override
    public void recordSalaryView(UUID organizationId, UUID actorUserId, UUID employeeId, String screen) {
        SalaryAccessLog log = new SalaryAccessLog();
        log.setOrganizationId(organizationId);
        log.setActorId(actorUserId);
        log.setEmployeeId(employeeId);
        log.setScreen(screen);
        salaryAccessLogRepository.save(log);
        record(
                organizationId,
                actorUserId,
                AuditEventType.SALARY_VIEWED,
                "employee",
                employeeId.toString(),
                Map.of("screen", screen == null ? "" : screen));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AuditEntry> search(
            UUID organizationId,
            String eventType,
            UUID actorId,
            String objectType,
            Instant from,
            Instant to,
            Pageable pageable) {
        return auditLogRepository
                .search(
                        organizationId,
                        eventType == null ? "" : eventType,
                        actorId,
                        objectType == null ? "" : objectType,
                        from,
                        to,
                        pageable)
                .map(log -> new AuditEntry(
                        log.getId(),
                        log.getAt(),
                        log.getActorId(),
                        null,
                        log.getEventType(),
                        log.getObjectType(),
                        log.getObjectId(),
                        log.getDetails(),
                        log.getIp()));
    }
}
