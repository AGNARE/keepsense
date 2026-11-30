package com.keepsense.risk.repo;

import com.keepsense.risk.domain.RiskRecalcJob;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskRecalcJobRepository extends JpaRepository<RiskRecalcJob, UUID> {

    Optional<RiskRecalcJob> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<RiskRecalcJob> findTop20ByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);
}
