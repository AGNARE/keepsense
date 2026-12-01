package com.keepsense.surveys.repo;

import com.keepsense.surveys.domain.PulseTemplate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PulseTemplateRepository extends JpaRepository<PulseTemplate, UUID> {

    Optional<PulseTemplate> findFirstByOrganizationIdAndActiveTrueOrderByVersionDesc(UUID organizationId);

    Optional<PulseTemplate> findFirstByOrganizationIdOrderByVersionDesc(UUID organizationId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update PulseTemplate t set t.active = false where t.organizationId = :orgId and t.active = true")
    int deactivateAll(@Param("orgId") UUID organizationId);
}
