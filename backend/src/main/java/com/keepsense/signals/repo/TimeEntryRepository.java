package com.keepsense.signals.repo;

import com.keepsense.signals.domain.TimeEntry;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, UUID> {

    Optional<TimeEntry> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Импорт CSV (FR-IMP-3): запись часов по внешнему ключу. */
    Optional<TimeEntry> findByOrganizationIdAndExternalId(UUID organizationId, String externalId);

    /** Импорт без внешнего ключа: идемпотентность по «сотрудник + дата + задача». */
    Optional<TimeEntry> findFirstByOrganizationIdAndEmployeeIdAndDateAndTaskId(
            UUID organizationId, UUID employeeId, LocalDate date, UUID taskId);

    Optional<TimeEntry> findFirstByOrganizationIdAndEmployeeIdAndDateAndTaskIdIsNull(
            UUID organizationId, UUID employeeId, LocalDate date);

    List<TimeEntry> findByOrganizationIdAndEmployeeIdAndDateBetween(
            UUID organizationId, UUID employeeId, LocalDate from, LocalDate to);

    boolean existsByOrganizationIdAndEmployeeIdAndDateAndTaskId(
            UUID organizationId, UUID employeeId, LocalDate date, UUID taskId);

    boolean existsByOrganizationIdAndEmployeeIdAndDateAndTaskIdIsNull(
            UUID organizationId, UUID employeeId, LocalDate date);

    @Query("""
            select t from TimeEntry t
            where t.organizationId = :orgId
              and t.employeeId = :employeeId
              and (:from is null or t.date >= :from)
              and (:to is null or t.date <= :to)
            """)
    Page<TimeEntry> searchByEmployee(
            @Param("orgId") UUID organizationId,
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);

    @Query("""
            select t from TimeEntry t
            where t.organizationId = :orgId
              and t.employeeId in :employeeIds
              and (:from is null or t.date >= :from)
              and (:to is null or t.date <= :to)
            """)
    Page<TimeEntry> searchByEmployees(
            @Param("orgId") UUID organizationId,
            @Param("employeeIds") Collection<UUID> employeeIds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);
}
