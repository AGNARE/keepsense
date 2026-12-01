package com.keepsense.projects.repo;

import com.keepsense.projects.domain.Task;
import com.keepsense.projects.domain.TaskPriority;
import com.keepsense.projects.domain.TaskStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    Optional<Task> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Импорт CSV (FR-IMP-3): поиск задачи по внешнему ключу в рамках организации. */
    Optional<Task> findByOrganizationIdAndExternalId(UUID organizationId, String externalId);

    List<Task> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /** Колонки доски: задачи проекта без фильтра по статусу, фильтры доски (FR-PRJ-5). */
    @Query("""
            select t from Task t
            where t.organizationId = :orgId
              and t.projectId = :projectId
              and t.archivedAt is null
              and (:assigneeId is null or t.assigneeId = :assigneeId)
              and (:priority is null or t.priority = :priority)
              and (:q = '' or lower(t.title) like lower(concat('%', :q, '%')))
            """)
    List<Task> board(
            @Param("orgId") UUID organizationId,
            @Param("projectId") UUID projectId,
            @Param("assigneeId") UUID assigneeId,
            @Param("priority") TaskPriority priority,
            @Param("q") String query);

    /** План-график: только задачи с плановыми датами (FR-PRJ-6). */
    @Query("""
            select t from Task t
            where t.organizationId = :orgId
              and t.projectId = :projectId
              and t.archivedAt is null
              and (t.plannedStart is not null or t.dueDate is not null)
            """)
    List<Task> timeline(@Param("orgId") UUID organizationId, @Param("projectId") UUID projectId);

    @Query("""
            select t from Task t
            where t.organizationId = :orgId
              and t.assigneeId = :employeeId
              and t.archivedAt is null
              and (:status is null or t.status = :status)
              and (:projectId is null or t.projectId = :projectId)
              and (:onlyOverdue = false
                   or (t.dueDate is not null and t.dueDate < :today and t.status <> :doneStatus))
              and (:q = '' or lower(t.title) like lower(concat('%', :q, '%')))
            """)
    Page<Task> myTasks(
            @Param("orgId") UUID organizationId,
            @Param("employeeId") UUID employeeId,
            @Param("status") TaskStatus status,
            @Param("projectId") UUID projectId,
            @Param("onlyOverdue") boolean onlyOverdue,
            @Param("today") LocalDate today,
            @Param("doneStatus") TaskStatus doneStatus,
            @Param("q") String query,
            Pageable pageable);

    /** Открытые задачи исполнителя (нагрузка, 5.2). Архивные не участвуют (FR-PRJ-4). */
    List<Task> findByOrganizationIdAndAssigneeIdAndArchivedAtIsNullAndStatusIn(
            UUID organizationId, UUID employeeId, Collection<TaskStatus> statuses);

    /** Открытые задачи набора сотрудников — очередь руководителя (FR-HOME-1). */
    List<Task> findByOrganizationIdAndAssigneeIdInAndArchivedAtIsNullAndStatusIn(
            UUID organizationId, Collection<UUID> assigneeIds, Collection<TaskStatus> statuses);

    /** Завершённые задачи за период (KPI, 5.3). Архивные остаются в KPI прошедших периодов (FR-PRJ-4). */
    List<Task> findByOrganizationIdAndAssigneeIdAndCompletedAtGreaterThanEqualAndCompletedAtLessThan(
            UUID organizationId, UUID employeeId, Instant from, Instant to);

    /** Счётчики задач по проектам для портфеля: одна выборка вместо N+1. */
    @Query("""
            select t.projectId as projectId,
                   count(t) as total,
                   sum(case when t.status <> :doneStatus then 1 else 0 end) as open
            from Task t
            where t.organizationId = :orgId
              and t.projectId in :projectIds
              and t.archivedAt is null
            group by t.projectId
            """)
    List<ProjectTaskCount> countsByProjects(
            @Param("orgId") UUID organizationId,
            @Param("projectIds") Collection<UUID> projectIds,
            @Param("doneStatus") TaskStatus doneStatus);

    interface ProjectTaskCount {

        UUID getProjectId();

        long getTotal();

        long getOpen();
    }
}
