package com.keepsense.org.repo;

import com.keepsense.org.domain.Employee;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmployeeRepository extends JpaRepository<Employee, UUID> {

    Optional<Employee> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<Employee> findByOrganizationIdAndEmailIgnoreCase(UUID organizationId, String email);

    Optional<Employee> findByOrganizationIdAndExternalId(UUID organizationId, String externalId);

    List<Employee> findByOrganizationIdAndStatus(UUID organizationId, EmployeeStatus status);

    List<Employee> findByOrganizationIdAndStatusIn(UUID organizationId, Collection<EmployeeStatus> statuses);

    List<Employee> findByOrganizationId(UUID organizationId);

    List<Employee> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    List<Employee> findByManagerId(UUID managerId);

    long countByOrganizationIdAndStatus(UUID organizationId, EmployeeStatus status);

    boolean existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(UUID organizationId, String email, UUID id);

    /**
     * Поиск с фильтрами (FR-ORG-5). Когда {@code applyVisibility = false}, фильтр по идентификаторам не применяется
     * (область видимости ALL); коллекция всё равно должна быть непустой и не null.
     *
     * <p>Строка поиска сопоставляется с ФИО и e-mail: по e-mail сотрудника находят интеграции и тесты
     * ({@code GET /employees?query=}), а в интерфейсе поиск по ФИО остаётся основным.
     */
    @Query("""
            select e from Employee e
            where e.organizationId = :orgId
              and (:q = ''
                   or lower(e.fullName) like lower(concat('%', :q, '%'))
                   or lower(coalesce(e.email, '')) like lower(concat('%', :q, '%')))
              and (:departmentId is null or e.departmentId = :departmentId)
              and (:grade is null or e.grade = :grade)
              and (:status is null or e.status = :status)
              and (:applyVisibility = false or e.id in :visibleIds)
            """)
    Page<Employee> search(
            @Param("orgId") UUID organizationId,
            @Param("q") String query,
            @Param("departmentId") UUID departmentId,
            @Param("grade") Grade grade,
            @Param("status") EmployeeStatus status,
            @Param("applyVisibility") boolean applyVisibility,
            @Param("visibleIds") Collection<UUID> visibleIds,
            Pageable pageable);
}
