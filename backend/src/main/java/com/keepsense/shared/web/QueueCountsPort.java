package com.keepsense.shared.web;

import com.keepsense.shared.security.Role;
import java.util.Map;
import java.util.UUID;

/**
 * Порт счётчиков «Моей очереди» для {@code /api/v1/me} (FR-HOME-2: счётчики в меню = размеры блоков).
 * Реализуется модулем {@code analytics}.
 */
public interface QueueCountsPort {

    Map<String, Long> counts(UUID organizationId, UUID userId, UUID employeeId, Role role);
}
