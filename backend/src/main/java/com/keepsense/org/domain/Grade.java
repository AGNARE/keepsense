package com.keepsense.org.domain;

/** Грейд сотрудника (FR-ORG-1). */
public enum Grade {
    JUNIOR("Младший"),
    MIDDLE("Средний"),
    SENIOR("Старший"),
    LEAD("Ведущий");

    private final String titleRu;

    Grade(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}
