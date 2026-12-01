package com.keepsense.signals.repo;

import com.keepsense.signals.domain.Absence;
import com.keepsense.signals.domain.AbsenceType;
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

public interface AbsenceRepository extends JpaRepository<Absence, UUID> {

    Optional<Absence> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Импорт CSV (FR-IMP-3): отсутствие по внешнему ключу. */
    Optional<Absence> findByOrganizationIdAndExternalId(UUID organizationId, String externalId);

    /** Импорт без внешнего ключа: идемпотентность по «сотрудник + период + тип». */
    Optional<Absence> findFirstByOrganizationIdAndEmployeeIdAndDateFromAndDateToAndType(
            UUID organizationId, UUID employeeId, LocalDate dateFrom, LocalDate dateTo, AbsenceType type);

    /** Отсутствия, пересекающиеся с интервалом {@code [from, to]}. */
    List<Absence> findByOrganizationIdAndEmployeeIdAndDateFromLessThanEqualAndDateToGreaterThanEqual(
            UUID organizationId, UUID employeeId, LocalDate to, LocalDate from);

    @Query("""
            select a from Absence a
            where a.organizationId = :orgId
              and a.employeeId = :employeeId
              and (:from is null or a.dateTo >= :from)
              and (:to is null or a.dateFrom <= :to)
            """)
    Page<Absence> searchByEmployee(
            @Param("orgId") UUID organizationId,
            @Param("employeeId") UUID employeeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);

    @Query("""
            select a from Absence a
            where a.organizationId = :orgId
              and a.employeeId in :employeeIds
              and (:from is null or a.dateTo >= :from)
              and (:to is null or a.dateFrom <= :to)
            """)
    Page<Absence> searchByEmployees(
            @Param("orgId") UUID organizationId,
            @Param("employeeIds") Collection<UUID> employeeIds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);
}
