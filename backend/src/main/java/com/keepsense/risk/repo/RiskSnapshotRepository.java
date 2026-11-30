package com.keepsense.risk.repo;

import com.keepsense.risk.domain.RiskSnapshot;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskSnapshotRepository extends JpaRepository<RiskSnapshot, UUID> {

    Optional<RiskSnapshot> findFirstByEmployeeIdOrderByComputedAtDesc(UUID employeeId);

    List<RiskSnapshot> findTop30ByEmployeeIdOrderByComputedAtDesc(UUID employeeId);

    Optional<RiskSnapshot> findFirstByEmployeeIdAndComputedAtLessThanEqualOrderByComputedAtDesc(
            UUID employeeId, Instant threshold);

    List<RiskSnapshot> findByOrganizationIdAndEmployeeIdInOrderByComputedAtDesc(
            UUID organizationId, Collection<UUID> employeeIds);

    List<RiskSnapshot> findByIdIn(Collection<UUID> ids);

    Optional<RiskSnapshot> findFirstByOrganizationIdAndEmployeeIdOrderByComputedAtDesc(
            UUID organizationId, UUID employeeId);
}
