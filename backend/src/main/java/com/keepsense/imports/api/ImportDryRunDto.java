package com.keepsense.imports.api;

import java.util.List;

/**
 * Результат пробного прогона (FR-IMP-2): сколько будет создано, обновлено и пропущено, первые 50 ошибок,
 * распознанные и неизвестные колонки. Ничего не пишет в домен.
 */
public record ImportDryRunDto(
        java.util.UUID jobId,
        int total,
        int created,
        int updated,
        int skipped,
        List<ImportErrorDto> errors,
        List<String> columns,
        List<String> unmappedColumns) {}
