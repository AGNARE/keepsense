package com.keepsense.analytics.repo;

import com.keepsense.analytics.domain.AnalyticsEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnalyticsEventRepository extends JpaRepository<AnalyticsEvent, UUID> {

    @Query("""
            select count(distinct e.userId) from AnalyticsEvent e
             where e.organizationId = :orgId
               and e.at >= :from
               and e.at < :to
               and e.userId is not null
            """)
    long countDistinctUsers(
            @Param("orgId") UUID organizationId, @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select e.role as role, count(distinct e.userId) as users
              from AnalyticsEvent e
             where e.organizationId = :orgId
               and e.at >= :from
               and e.at < :to
               and e.userId is not null
             group by e.role
            """)
    List<RoleUsers> countDistinctUsersByRole(
            @Param("orgId") UUID organizationId, @Param("from") Instant from, @Param("to") Instant to);

    List<AnalyticsEvent> findByOrganizationIdAndNameAndAtGreaterThanEqualAndAtLessThan(
            UUID organizationId, String name, Instant from, Instant to);

    interface RoleUsers {

        String getRole();

        long getUsers();
    }
}
