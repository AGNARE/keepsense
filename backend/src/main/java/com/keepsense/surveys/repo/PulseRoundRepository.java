package com.keepsense.surveys.repo;

import com.keepsense.surveys.domain.PulseRound;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PulseRoundRepository extends JpaRepository<PulseRound, UUID> {

    Optional<PulseRound> findFirstByOrganizationIdOrderByOpensAtDesc(UUID organizationId);

    Optional<PulseRound> findFirstByOrganizationIdAndOpensAtLessThanEqualAndClosesAtGreaterThanEqualOrderByOpensAtDesc(
            UUID organizationId, Instant now, Instant sameNow);

    Optional<PulseRound> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<PulseRound> findByOrganizationIdAndOpensAtLessThanEqualOrderByOpensAtDesc(
            UUID organizationId, Instant at, Pageable pageable);
}
