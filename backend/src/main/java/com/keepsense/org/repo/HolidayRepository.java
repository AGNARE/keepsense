package com.keepsense.org.repo;

import com.keepsense.org.domain.Holiday;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, UUID> {

    Optional<Holiday> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Holiday> findByOrganizationIdAndDateBetween(UUID organizationId, LocalDate from, LocalDate to);

    List<Holiday> findByOrganizationIdOrderByDateAsc(UUID organizationId);

    boolean existsByOrganizationIdAndDate(UUID organizationId, LocalDate date);
}
