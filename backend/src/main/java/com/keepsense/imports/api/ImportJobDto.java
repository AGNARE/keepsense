package com.keepsense.imports.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Карточка импорта для истории и прогресса (FR-IMP-5, FR-IMP-8).
 *
 * <p>Имена счётчиков — как в разделе 7.7 ТЗ (`created_count` → {@code createdCount}): их же читает интерфейс.
 * Пробный прогон отвечает другой формой ({@code created}/{@code updated}/{@code skipped}) — это контракт FR-IMP-2.
 */
public record ImportJobDto(
        UUID id,
        String entity,
        String entityTitle,
        String fileName,
        String status,
        UUID createdBy,
        int total,
        int createdCount,
        int updatedCount,
        int skippedCount,
        int errorCount,
        int progress,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt) {

    /** Подробная карточка: те же поля плюс первые 50 ошибок строк (FR-IMP-2). */
    public record Detail(
            UUID id,
            String entity,
            String entityTitle,
            String fileName,
            String status,
            UUID createdBy,
            int total,
            int createdCount,
            int updatedCount,
            int skippedCount,
            int errorCount,
            int progress,
            Instant createdAt,
            Instant startedAt,
            Instant finishedAt,
            List<ImportErrorDto> errors) {

        public static Detail of(ImportJobDto job, List<ImportErrorDto> errors) {
            return new Detail(
                    job.id(),
                    job.entity(),
                    job.entityTitle(),
                    job.fileName(),
                    job.status(),
                    job.createdBy(),
                    job.total(),
                    job.createdCount(),
                    job.updatedCount(),
                    job.skippedCount(),
                    job.errorCount(),
                    job.progress(),
                    job.createdAt(),
                    job.startedAt(),
                    job.finishedAt(),
                    errors);
        }
    }
}
