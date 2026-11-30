package com.keepsense.actions.repo;

import com.keepsense.actions.domain.IdempotencyKey;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    Optional<IdempotencyKey> findByOrganizationIdAndUserIdAndKey(UUID organizationId, UUID userId, String key);

    long deleteByOrganizationIdAndUserIdAndKeyAndCreatedAtBefore(
            UUID organizationId, UUID userId, String key, Instant threshold);
}