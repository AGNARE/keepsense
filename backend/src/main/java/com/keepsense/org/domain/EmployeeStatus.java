package com.keepsense.org.domain;

/** Статус сотрудника (FR-ORG-2). */
public enum EmployeeStatus {
    ACTIVE("Работает"),
    ON_LEAVE("В отпуске"),
    LEFT("Ушёл");

    private final String titleRu;

    EmployeeStatus(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}
