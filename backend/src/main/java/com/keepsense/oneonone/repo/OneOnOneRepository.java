package com.keepsense.oneonone.repo;

import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OneOnOneRepository extends JpaRepository<OneOnOne, UUID> {

    Optional<OneOnOne> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Встречи, где сотрудник — участник или организатор (область видимости уже посчитана политикой). */
    @Query("""
            select m from OneOnOne m
             where m.organizationId = :orgId
               and (m.employeeId in :employeeIds or m.organizerId in :employeeIds)
             order by m.scheduledAt desc
            """)
    List<OneOnOne> visible(
            @Param("orgId") UUID organizationId, @Param("employeeIds") Collection<UUID> employeeIds);

    List<OneOnOne> findByOrganizationIdAndStatusAndScheduledAtBefore(
            UUID organizationId, OneOnOneStatus status, Instant before);

    List<OneOnOne> findByOrganizationIdAndStatusAndScheduledAtBetween(
            UUID organizationId, OneOnOneStatus status, Instant from, Instant to);

    /** Завершённые и пропущенные встречи сотрудника за интервал — для признака missed_1on1_ratio (ТЗ 5.1 п. 6). */
    List<OneOnOne> findByOrganizationIdAndEmployeeIdAndStatusInAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
            UUID organizationId,
            UUID employeeId,
            Collection<OneOnOneStatus> statuses,
            Instant from,
            Instant to);
}
