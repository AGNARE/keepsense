package com.keepsense.risk.service;

import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.shared.event.Events;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Дебаунс пересчёта риска (ТЗ 6.4): события собирают идентификаторы сотрудников, раз в 5 секунд пачка уходит
 * в пересчёт. Идемпотентно: повторный пересчёт того же сотрудника просто обновляет снимок.
 */
@Component
public class RiskRecalculationTrigger {

    private static final Logger log = LoggerFactory.getLogger(RiskRecalculationTrigger.class);

    private final RiskService riskService;
    private final Map<UUID, Set<UUID>> pending = new ConcurrentHashMap<>();

    public RiskRecalculationTrigger(RiskService riskService) {
        this.riskService = riskService;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onEmployeeChanged(Events.EmployeeChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onTaskChanged(Events.TaskChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onTimeEntryChanged(Events.TimeEntryChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onAbsenceChanged(Events.AbsenceChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onManagerRatingChanged(Events.ManagerRatingChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onSurveyAnswered(Events.SurveyAnswered event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onOneOnOneChanged(Events.OneOnOneChanged event) {
        collect(event.organizationId(), event.employeeIds());
    }

    @TransactionalEventListener
    public void onImportCompleted(Events.ImportCompleted event) {
        collect(event.organizationId(), event.employeeIds());
    }

    private void collect(UUID organizationId, Set<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return;
        }
        pending.compute(organizationId, (key, current) -> {
            Set<UUID> set = current == null ? ConcurrentHashMap.newKeySet() : current;
            set.addAll(employeeIds);
            return set;
        });
    }

    /** Каждые 5 секунд: сотрудники, накопившиеся с прошлого прохода. */
    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    @SchedulerLock(name = "risk-recalc-flush", lockAtMostFor = "PT5M", lockAtLeastFor = "PT1S")
    public void flush() {
        for (Map.Entry<UUID, Set<UUID>> entry : new ArrayList<>(pending.entrySet())) {
            UUID organizationId = entry.getKey();
            Set<UUID> employeeIds = pending.remove(organizationId);
            if (employeeIds == null || employeeIds.isEmpty()) {
                continue;
            }
            List<UUID> batch = new ArrayList<>(employeeIds);
            log.debug("Пересчёт риска: {} сотрудников", batch.size());
            for (UUID employeeId : batch) {
                try {
                    riskService.recalculate(organizationId, employeeId, RiskTrigger.EVENT);
                } catch (RuntimeException e) {
                    log.warn("Не удалось пересчитать {}: {}", employeeId, e.getMessage());
                }
            }
        }
    }
}
