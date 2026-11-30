package com.keepsense.signals.repo;

import com.keepsense.signals.domain.SignalSnapshot;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SignalSnapshotRepository extends JpaRepository<SignalSnapshot, UUID> {

    Optional<SignalSnapshot> findTopByEmployeeIdOrderByComputedAtDesc(UUID employeeId);

    Optional<SignalSnapshot> findTopByEmployeeIdAndOrganizationIdOrderByComputedAtDesc(
            UUID employeeId, UUID organizationId);

    List<SignalSnapshot> findByOrganizationIdAndEmployeeIdInOrderByComputedAtDesc(
            UUID organizationId, Collection<UUID> employeeIds);
}
