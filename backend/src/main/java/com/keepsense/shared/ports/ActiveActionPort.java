package com.keepsense.shared.ports;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Порт «есть ли активное действие» для радара рисков (FR-RSK-4): реализуется модулем {@code actions}.
 */
public interface ActiveActionPort {

    /** Сотрудники из набора, у которых есть действие в статусе PROPOSED или APPROVED. */
    Set<UUID> withActiveAction(UUID organizationId, Collection<UUID> employeeIds);
}
