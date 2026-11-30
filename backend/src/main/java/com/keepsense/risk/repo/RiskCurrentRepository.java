package com.keepsense.risk.repo;

import com.keepsense.risk.domain.RiskCurrent;
import com.keepsense.risk.domain.RiskLevel;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RiskCurrentRepository extends JpaRepository<RiskCurrent, UUID> {

    Optional<RiskCurrent> findByEmployeeId(UUID employeeId);

    List<RiskCurrent> findByOrganizationId(UUID organizationId);

    @Query("""
            select rc from RiskCurrent rc
            where rc.organizationId = :orgId
              and (:applyLevel = false or rc.level in :levels)
              and (:applyIds = false or rc.employeeId in :employeeIds)
            """)
    Page<RiskCurrent> search(
            @Param("orgId") UUID organizationId,
            @Param("applyLevel") boolean applyLevel,
            @Param("levels") Collection<RiskLevel> levels,
            @Param("applyIds") boolean applyIds,
            @Param("employeeIds") Collection<UUID> employeeIds,
            Pageable pageable);
}
