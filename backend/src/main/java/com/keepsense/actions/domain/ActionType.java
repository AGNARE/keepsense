package com.keepsense.actions.domain;

/** Тип действия HR (FR-ACT-1): мера удержания или поощрение (премия). */
public enum ActionType {
    RETENTION_MEASURE("Мера удержания"),
    BONUS("Поощрение");

    private final String titleRu;

    ActionType(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }

    /** Только премия расходует бюджет мотивации (FR-ACT-6). */
    public boolean spendsBudget() {
        return this == BONUS;
    }
}