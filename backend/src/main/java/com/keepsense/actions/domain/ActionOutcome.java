package com.keepsense.actions.domain;

/** Итог выполненного действия (FR-ACT-7, 5.10). */
public enum ActionOutcome {
    EFFECTIVE("Эффективно"),
    PARTIAL("Частично"),
    NOT_EFFECTIVE("Неэффективно"),
    UNKNOWN("Не оценено");

    private final String titleRu;

    ActionOutcome(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}