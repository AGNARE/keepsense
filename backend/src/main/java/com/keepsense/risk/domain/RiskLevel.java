package com.keepsense.risk.domain;

/** Уровень риска. «Уровень внимания», не вероятность ухода в обывательском смысле (принцип 1.6.6). */
public enum RiskLevel {
    LOW("Низкий"),
    MEDIUM("Средний"),
    HIGH("Высокий"),
    NONE("Нет оценки");

    private final String titleRu;

    RiskLevel(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }

    /** Уровень по баллу 0–100 и порогам организации (ТЗ 5.6). Пороги считает бэкенд, ML их не знает. */
    public static RiskLevel of(Integer score, int lowThreshold, int highThreshold) {
        if (score == null) {
            return NONE;
        }
        if (score < lowThreshold) {
            return LOW;
        }
        if (score < highThreshold) {
            return MEDIUM;
        }
        return HIGH;
    }
}
