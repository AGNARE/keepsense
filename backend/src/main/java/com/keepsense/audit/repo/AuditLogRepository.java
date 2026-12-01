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

    /**
     * Журнал с фильтрами (FR-AUD-2).
     *
     * <p>Условия «параметр пуст — не фильтруем» записаны через {@code coalesce}: у голого {@code :param is null}
     * PostgreSQL не может вывести тип параметра и падает с «не удалось определить тип данных параметра».
     */
    @Query("""
            select a from AuditLog a
            where a.organizationId = :orgId
              and (coalesce(:eventType, '') = '' or a.eventType = :eventType)
              and a.actorId = coalesce(:actorId, a.actorId)
              and (coalesce(:objectType, '') = '' or a.objectType = :objectType)
              and a.at >= coalesce(:from, a.at)
              and a.at <= coalesce(:to, a.at)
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
