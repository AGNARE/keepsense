package com.keepsense.imports;

import com.keepsense.imports.domain.ImportEntity;

/** Текст уведомления {@code IMPORT_FINISHED} (D-102): одинаковый для успеха и отказа. */
public final class NotificationSummary {

    private NotificationSummary() {}

    public static String describe(ImportEntity entity, int created, int updated, int skipped, int errors) {
        String title = entity == null ? "Данные" : entity.titleRu();
        return title + ": создано " + created + ", обновлено " + updated + ", пропущено " + skipped
                + ", ошибок " + errors;
    }
}
