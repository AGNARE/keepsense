package com.keepsense.risk.domain;

/** Алгоритм оценки риска (ТЗ 9.3). Выбор хранится в настройках организации. */
public enum RiskAlgorithm {
    LOGREG("Логистическая регрессия"),
    RANDOM_FOREST("Случайный лес"),
    GRADIENT_BOOSTING("Градиентный бустинг"),
    RULES("Правила (без обучения)");

    private final String titleRu;

    RiskAlgorithm(String titleRu) {
        this.titleRu = titleRu;
    }

    public String titleRu() {
        return titleRu;
    }

    public static RiskAlgorithm fromCode(String code) {
        for (RiskAlgorithm algorithm : values()) {
            if (algorithm.name().equalsIgnoreCase(code)) {
                return algorithm;
            }
        }
        throw new IllegalArgumentException("Неизвестный алгоритм: " + code);
    }
}
