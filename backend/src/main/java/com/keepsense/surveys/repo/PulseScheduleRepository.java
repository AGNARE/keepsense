package com.keepsense.surveys.repo;

import com.keepsense.surveys.domain.PulseSchedule;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PulseScheduleRepository extends JpaRepository<PulseSchedule, UUID> {

    Optional<PulseSchedule> findByOrganizationId(UUID organizationId);
}
