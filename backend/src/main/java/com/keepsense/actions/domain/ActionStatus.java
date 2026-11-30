package com.keepsense.actions.domain;

/** Статус действия (FR-ACT-3). */
public enum ActionStatus {
    PROPOSED("На согласовании"),
    APPROVED("Утверждено"),
    REJECTED("Отклонено"),
    CANCELLED("Отменено"),
    DONE("Выполнено");

    private final String titleRu;

    ActionStatus(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }

    /** Активные действия: по ним ещё принимается решение или они в работе (FR-ACT-5, ActiveActionPort). */
    public boolean isActive() {
        return this == PROPOSED || this == APPROVED;
    }

    /** Закрытые действия: решения по ним уже не меняются. */
    public boolean isClosed() {
        return this == REJECTED || this == CANCELLED || this == DONE;
    }
}