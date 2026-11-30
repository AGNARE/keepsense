package com.keepsense.identity.repo;

import com.keepsense.identity.domain.Invitation;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationRepository extends JpaRepository<Invitation, UUID> {

    Optional<Invitation> findByTokenHash(String tokenHash);

    Optional<Invitation> findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(UUID userId);
}
