package com.keepsense.actions.domain;

import com.keepsense.settings.SettingsFacade;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Расчёт суммы премии (5.7, BR-ACT-4): {@code оклад × процент уровня × множитель (для RETAIN_PRIORITY)},
 * но не больше {@code max_bonus_pct} от оклада. Сумму всегда считает сервер; руководитель её не видит.
 */
public final class RewardCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private RewardCalculator() {}

    /** Процент уровня S/M/L из настроек организации. */
    public static BigDecimal percentFor(RewardLevel level, SettingsFacade.RewardSettings settings) {
        if (level == null) {
            throw new IllegalArgumentException("Уровень поощрения обязателен");
        }
        if (settings == null) {
            throw new IllegalArgumentException("Настройки уровней поощрения обязательны");
        }
        return switch (level) {
            case S -> nz(settings.levelSPct());
            case M -> nz(settings.levelMPct());
            case L -> nz(settings.levelLPct());
        };
    }

    /**
     * Сумма премии.
     *
     * @param salary месячный оклад сотрудника (не {@code null})
     * @param retentionPriority сегмент RETAIN_PRIORITY (5.7) — включает множитель удержания
     */
    public static BigDecimal amount(
            BigDecimal salary, RewardLevel level, SettingsFacade.RewardSettings settings, boolean retentionPriority) {
        if (salary == null) {
            throw new IllegalArgumentException("Оклад сотрудника не задан");
        }
        if (salary.signum() < 0) {
            throw new IllegalArgumentException("Оклад не может быть отрицательным");
        }
        BigDecimal base = salary
                .multiply(percentFor(level, settings))
                .divide(HUNDRED, 6, RoundingMode.HALF_UP);
        BigDecimal multiplier = retentionPriority ? nz(settings.retentionMultiplier()).max(BigDecimal.ONE) : BigDecimal.ONE;
        BigDecimal gross = base.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
        BigDecimal cap = salary
                .multiply(nz(settings.maxBonusPct()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return gross.min(cap).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** Верхняя граница премии для подсказки в интерфейсе (не более {@code max_bonus_pct} от оклада). */
    public static BigDecimal cap(BigDecimal salary, SettingsFacade.RewardSettings settings) {
        if (salary == null || settings == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return salary.multiply(nz(settings.maxBonusPct()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}