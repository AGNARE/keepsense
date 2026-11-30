package com.keepsense.signals.repo;

import com.keepsense.signals.domain.ManagerRating;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManagerRatingRepository extends JpaRepository<ManagerRating, UUID> {

    Optional<ManagerRating> findByEmployeeIdAndPeriodAndOrganizationId(
            UUID employeeId, LocalDate period, UUID organizationId);

    List<ManagerRating> findByOrganizationIdAndPeriodAndEmployeeIdIn(
            UUID organizationId, LocalDate period, Collection<UUID> employeeIds);

    List<ManagerRating> findByOrganizationIdAndPeriod(UUID organizationId, LocalDate period);
}
