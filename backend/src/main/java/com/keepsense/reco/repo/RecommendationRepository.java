package com.keepsense.reco.repo;

import com.keepsense.reco.domain.Recommendation;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecommendationRepository extends JpaRepository<Recommendation, UUID> {

    Optional<Recommendation> findByEmployeeIdAndCurrentTrue(UUID employeeId);

    List<Recommendation> findByOrganizationIdAndEmployeeIdInAndCurrentTrue(
            UUID organizationId, Collection<UUID> employeeIds);

    List<Recommendation> findByOrganizationIdAndCurrentTrue(UUID organizationId);
}
