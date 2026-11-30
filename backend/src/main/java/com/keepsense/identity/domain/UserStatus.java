package com.keepsense.identity.domain;

/** Статус учётной записи (раздел 3.6). */
public enum UserStatus {
    INVITED("Приглашён"),
    ACTIVE("Активен"),
    BLOCKED("Заблокирован");

    private final String titleRu;

    UserStatus(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}
