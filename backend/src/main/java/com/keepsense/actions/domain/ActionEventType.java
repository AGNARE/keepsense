package com.keepsense.actions.domain;

/** Тип записи журнала действия (FR-ACT-12): кто, что, до/после. */
public enum ActionEventType {
    CREATED("Создано"),
    AUTO_APPROVED("Утверждено автоматически"),
    APPROVED("Утверждено"),
    SELF_APPROVED("Самоутверждение владельца"),
    REJECTED("Отклонено"),
    CANCELLED("Отменено"),
    DONE("Выполнено"),
    DUPLICATE_FORCED("Создано повторно с обоснованием"),
    SLA_REMINDER("Напоминание о согласовании"),
    SLA_ESCALATION("Эскалация владельцу"),
    SLA_OVERDUE("Просрочен срок действия"),
    FOLLOWUP_SAVED("Сохранена последующая оценка");

    private final String titleRu;

    ActionEventType(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}