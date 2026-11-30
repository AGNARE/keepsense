package com.keepsense.actions;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Публичный интерфейс модуля {@code actions} (правило 2 раздела 6.3). */
public interface ActionsFacade {

    /** Сотрудники из набора, у которых есть действие в статусе PROPOSED или APPROVED (FR-RSK-4). */
    Set<UUID> withActiveAction(UUID organizationId, Collection<UUID> employeeIds);

    long countProposed(UUID organizationId);

    long countOverdue(UUID organizationId);

    long countActiveForEmployee(UUID organizationId, UUID employeeId);

    boolean hasExit(UUID organizationId, UUID employeeId);
}