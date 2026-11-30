package com.keepsense.signals.repo;

import com.keepsense.signals.domain.KpiRecord;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KpiRecordRepository extends JpaRepository<KpiRecord, UUID> {

    Optional<KpiRecord> findByEmployeeIdAndPeriodAndOrganizationId(
            UUID employeeId, LocalDate period, UUID organizationId);

    Optional<KpiRecord> findTopByEmployeeIdOrderByPeriodDesc(UUID employeeId);
}
