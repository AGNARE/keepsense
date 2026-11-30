package com.keepsense.shared.security;

import java.util.Set;
import java.util.UUID;

/**
 * Порт доступа к проектам для {@link AccessPolicy}: реализуется модулем {@code projects}.
 *
 * <p>Интерфейс нужен, чтобы {@code identity} не зависело от {@code projects} напрямую (ArchUnit, правило 4).
 */
public interface ProjectAccessPort {

    boolean isOwner(UUID employeeId, UUID projectId);

    boolean isMember(UUID employeeId, UUID projectId);

    boolean hasAnyMember(UUID projectId, Set<UUID> employeeIds);
}
