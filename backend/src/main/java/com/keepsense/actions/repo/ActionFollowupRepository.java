package com.keepsense.actions.repo;

import com.keepsense.actions.domain.ActionFollowup;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActionFollowupRepository extends JpaRepository<ActionFollowup, UUID> {

    List<ActionFollowup> findByActionId(UUID actionId);

    Optional<ActionFollowup> findByActionIdAndDays(UUID actionId, short days);

    boolean existsByActionIdAndDays(UUID actionId, short days);

    List<ActionFollowup> findByOrganizationIdAndActionIdIn(
            UUID organizationId, Collection<UUID> actionIds);
}