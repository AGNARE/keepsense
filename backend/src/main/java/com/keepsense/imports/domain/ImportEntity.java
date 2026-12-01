package com.keepsense.imports.domain;

import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.Permission;
import java.util.Locale;

/**
 * Сущности импорта (FR-IMP-1): сотрудники, задачи, часы, отсутствия.
 *
 * <p>Код сущности — часть URL ({@code /api/v1/imports/{entity}}), поэтому разбор строгий: неизвестная
 * сущность — 404, а не «угадывание».
 */
public enum ImportEntity {
    EMPLOYEES("employees", "Сотрудники", Permission.EMPLOYEE_WRITE),
    TASKS("tasks", "Задачи", Permission.TASK_WRITE),
    TIME_ENTRIES("time_entries", "Часы", Permission.TIMEENTRY_WRITE),
    ABSENCES("absences", "Отсутствия", Permission.ABSENCE_WRITE);

    private final String code;
    private final String titleRu;
    private final Permission writePermission;

    ImportEntity(String code, String titleRu, Permission writePermission) {
        this.code = code;
        this.titleRu = titleRu;
        this.writePermission = writePermission;
    }

    public String code() {
        return code;
    }

    public String titleRu() {
        return titleRu;
    }

    /** Право на запись сущности (раздел 3.2): проверяется вместе с {@code import.run}. */
    public Permission writePermission() {
        return writePermission;
    }

    public static ImportEntity fromCode(String code) {
        String normalized = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
        for (ImportEntity entity : values()) {
            if (entity.code.equals(normalized)) {
                return entity;
            }
        }
        throw ApiException.notFound("Неизвестная сущность импорта: " + code);
    }
}
