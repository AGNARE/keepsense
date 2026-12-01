package com.keepsense.imports.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Задача импорта CSV (FR-IMP-5, FR-IMP-8): файл, кто и когда, итоги и прогресс.
 *
 * <p>Таблица создана в V1; счётчики обновляются по ходу обработки, поэтому клиент видит прогресс, а не только
 * финальный результат. {@code reportPath} не используется: отчёт об ошибках строится из таблицы
 * {@code import_error}, чтобы переживать перезапуски и не зависеть от файловой системы.
 */
@Getter
@Setter
@Entity
@Table(name = "import_job")
public class ImportJob extends BaseEntity {

    @Convert(converter = ImportEntityConverter.class)
    @Column(name = "entity", nullable = false, length = 30)
    private ImportEntity entity;

    @Column(name = "file_name", nullable = false, length = 300)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ImportJobStatus status = ImportJobStatus.QUEUED;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "total", nullable = false)
    private int total;

    @Column(name = "created_count", nullable = false)
    private int createdCount;

    @Column(name = "updated_count", nullable = false)
    private int updatedCount;

    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "report_path", length = 500)
    private String reportPath;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    /** Обработано строк: сумма всех четырёх счётчиков. */
    public int processed() {
        return createdCount + updatedCount + skippedCount + errorCount;
    }

    /** Прогресс 0–100: по обработанным строкам, а не по времени. */
    public int progress() {
        if (status == ImportJobStatus.DONE) {
            return 100;
        }
        if (total <= 0) {
            return status == ImportJobStatus.QUEUED ? 0 : 100;
        }
        return Math.min(99, (int) Math.round(processed() * 100.0 / total));
    }
}
