package com.keepsense.imports;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code imports} для других модулей (правило 2 раздела 6.3).
 *
 * <p>Нужен блоку HR «Данные и опросы» (FR-HOME-1): очередь показывает реальный статус последнего импорта,
 * а не временную заглушку. Аналитика не имеет доступа к таблицам импорта и не должна его получать.
 */
public interface ImportsFacade {

    record ImportJobSummary(
            UUID id,
            String entity,
            String entityTitle,
            String fileName,
            String status,
            int total,
            int created,
            int updated,
            int skipped,
            int errors,
            Instant createdAt,
            Instant finishedAt) {}

    /** Последний импорт организации (любой статус) — для блока «Данные и опросы». */
    Optional<ImportJobSummary> latest(UUID organizationId);
}
