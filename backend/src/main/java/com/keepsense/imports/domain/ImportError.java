package com.keepsense.imports.domain;

import com.keepsense.shared.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Ошибка строки импорта (FR-IMP-2, FR-IMP-5): номер строки, колонка и причина на русском.
 *
 * <p>Хранится в базе, а не в CSV-файле на диске: отчёт доступен после перезапуска и не теряется при
 * горизонтальном масштабировании. {@code rowNumber} — номер строки в файле, начиная с 1 (шапка — строка 1).
 */
@Getter
@Setter
@Entity
@Table(name = "import_error")
public class ImportError extends BaseEntity {

    @Column(name = "import_job_id", nullable = false)
    private UUID importJobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "column_name", length = 120)
    private String columnName;

    @Column(nullable = false, length = 500)
    private String message;
}
