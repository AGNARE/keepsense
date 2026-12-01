package com.keepsense.notifications.repo;

import com.keepsense.notifications.domain.Notification;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    List<Notification> findByOrganizationIdAndUserIdOrderByCreatedAtDesc(
            UUID organizationId, UUID userId, Pageable pageable);

    long countByOrganizationIdAndUserIdAndReadAtIsNull(UUID organizationId, UUID userId);

    Optional<Notification> findByIdAndOrganizationIdAndUserId(UUID id, UUID organizationId, UUID userId);

    boolean existsByOrganizationIdAndUserIdAndTypeAndCreatedAtAfter(
            UUID organizationId, UUID userId, String type, Instant after);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Notification n
               set n.readAt = :now
             where n.organizationId = :orgId
               and n.userId = :userId
               and n.readAt is null
            """)
    int markAllRead(
            @Param("orgId") UUID organizationId, @Param("userId") UUID userId, @Param("now") Instant now);
}
