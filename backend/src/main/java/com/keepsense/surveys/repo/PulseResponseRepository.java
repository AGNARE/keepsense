package com.keepsense.surveys.repo;

import com.keepsense.surveys.domain.PulseResponse;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PulseResponseRepository extends JpaRepository<PulseResponse, UUID> {

    Optional<PulseResponse> findByRoundIdAndEmployeeId(UUID roundId, UUID employeeId);

    List<PulseResponse> findByRoundIdAndDraftFalse(UUID roundId);

    long countByRoundIdAndDraftFalse(UUID roundId);

    long countByRoundIdAndDraftFalseAndEmployeeIdIn(UUID roundId, Collection<UUID> employeeIds);

    List<PulseResponse> findByRoundIdAndDraftFalseAndEmployeeIdIn(UUID roundId, Collection<UUID> employeeIds);

    /** Ответы сотрудника за интервал — для признака satisfaction (ТЗ 5.5, FR-SRV-7). */
    List<PulseResponse> findByOrganizationIdAndEmployeeIdAndDraftFalseAndSubmittedAtGreaterThanEqualAndSubmittedAtLessThan(
            UUID organizationId, UUID employeeId, Instant from, Instant to);
}
