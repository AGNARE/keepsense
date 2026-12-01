package com.keepsense.projects.repo;

import com.keepsense.projects.domain.Project;
import com.keepsense.projects.domain.ProjectStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    Optional<Project> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Задачам из CSV нужен проект по названию — регистр не важен, важен точный текст (FR-IMP-1). */
    Optional<Project> findFirstByOrganizationIdAndNameIgnoreCase(UUID organizationId, String name);

    boolean existsByIdAndOwnerId(UUID id, UUID ownerId);

    /**
     * Портфель проектов (FR-PRJ-1, раздел 8.3).
     *
     * <p>Когда {@code applyVisibility = false} (scope ALL), фильтр по видимости не применяется: руководитель
     * и HR видят весь портфель. Для сотрудника ({@code SELF}) остаются только проекты, где он владелец или участник.
     */
    @Query("""
            select p from Project p
            where p.organizationId = :orgId
              and (:status is null or p.status = :status)
              and (:ownerId is null or p.ownerId = :ownerId)
              and (:q = '' or lower(p.name) like lower(concat('%', :q, '%')))
              and (:applyVisibility = false
                   or p.ownerId in :visibleIds
                   or exists (select m2 from Project p2 join p2.memberIds m2
                              where p2.id = p.id and m2 in :visibleIds))
            """)
    Page<Project> search(
            @Param("orgId") UUID organizationId,
            @Param("status") ProjectStatus status,
            @Param("ownerId") UUID ownerId,
            @Param("q") String query,
            @Param("applyVisibility") boolean applyVisibility,
            @Param("visibleIds") Collection<UUID> visibleIds,
            Pageable pageable);

    @Query("select count(m) from Project p join p.memberIds m where p.id = :projectId and m in :employeeIds")
    long countMembers(@Param("projectId") UUID projectId, @Param("employeeIds") Collection<UUID> employeeIds);

    @Query("select count(m) from Project p join p.memberIds m where p.id = :projectId")
    long countMembers(@Param("projectId") UUID projectId);
}
