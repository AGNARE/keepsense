package com.keepsense.actions.domain;

/** Уровень поощрения S/M/L (5.7): процент от месячного оклада задаётся настройками организации. */
public enum RewardLevel {
    S("S — базовый"),
    M("M — заметный"),
    L("L — высокий");

    private final String titleRu;

    RewardLevel(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }
}