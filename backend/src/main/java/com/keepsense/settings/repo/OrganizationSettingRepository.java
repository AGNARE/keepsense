package com.keepsense.settings.repo;

import com.keepsense.settings.domain.OrganizationSetting;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationSettingRepository extends JpaRepository<OrganizationSetting, UUID> {

    List<OrganizationSetting> findByOrganizationId(UUID organizationId);

    Optional<OrganizationSetting> findByOrganizationIdAndKey(UUID organizationId, String key);
}
