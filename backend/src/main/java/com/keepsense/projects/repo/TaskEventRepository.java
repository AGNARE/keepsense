package com.keepsense.projects.repo;

import com.keepsense.projects.domain.TaskEvent;
import com.keepsense.projects.domain.TaskEventType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskEventRepository extends JpaRepository<TaskEvent, UUID> {

    List<TaskEvent> findByTaskIdOrderByAtAsc(UUID taskId);

    /** Сколько задач исполнителя было переоткрыто за период (KPI 5.3: reopen_rate). */
    @Query("""
            select count(distinct e.taskId) from TaskEvent e
            where e.organizationId = :orgId
              and e.type = :type
              and e.at >= :from
              and e.at < :to
              and e.taskId in (select t.id from Task t where t.assigneeId = :employeeId)
            """)
    long countDistinctTasksByType(
            @Param("orgId") UUID organizationId,
            @Param("employeeId") UUID employeeId,
            @Param("type") TaskEventType type,
            @Param("from") Instant from,
            @Param("to") Instant to);
}
