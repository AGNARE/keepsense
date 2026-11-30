package com.keepsense.audit.repo;

import com.keepsense.audit.domain.AuditLog;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    @Query("""
            select a from AuditLog a
            where a.organizationId = :orgId
              and (:eventType = '' or a.eventType = :eventType)
              and (:actorId is null or a.actorId = :actorId)
              and (:objectType = '' or a.objectType = :objectType)
              and (:from is null or a.at >= :from)
              and (:to is null or a.at <= :to)
            """)
    Page<AuditLog> search(
            @Param("orgId") UUID organizationId,
            @Param("eventType") String eventType,
            @Param("actorId") UUID actorId,
            @Param("objectType") String objectType,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable);
}
