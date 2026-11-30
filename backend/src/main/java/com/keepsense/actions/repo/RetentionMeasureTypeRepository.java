package com.keepsense.actions.repo;

import com.keepsense.actions.domain.RetentionMeasureType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RetentionMeasureTypeRepository extends JpaRepository<RetentionMeasureType, UUID> {

    List<RetentionMeasureType> findByOrganizationIdOrderBySortAsc(UUID organizationId);

    Optional<RetentionMeasureType> findByOrganizationIdAndCode(UUID organizationId, String code);

    long countByOrganizationId(UUID organizationId);
}