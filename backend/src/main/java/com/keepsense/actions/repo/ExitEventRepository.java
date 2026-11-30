package com.keepsense.actions.repo;

import com.keepsense.actions.domain.ExitEvent;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExitEventRepository extends JpaRepository<ExitEvent, UUID> {

    List<ExitEvent> findByOrganizationIdOrderByLeftAtDesc(UUID organizationId);

    Optional<ExitEvent> findByEmployeeId(UUID employeeId);

    boolean existsByOrganizationIdAndEmployeeId(UUID organizationId, UUID employeeId);

    List<ExitEvent> findByOrganizationIdAndLeftAtGreaterThanEqual(UUID organizationId, LocalDate from);
}