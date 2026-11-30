package com.keepsense.actions.domain;

/** Тип ухода сотрудника (FR-OUT-1). */
public enum ExitType {
    VOLUNTARY("По собственному желанию"),
    INVOLUNTARY("По инициативе компании"),
    OTHER("Другое");

    private final String titleRu;

    ExitType(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}