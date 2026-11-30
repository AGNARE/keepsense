package com.keepsense.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.keepsense.actions.domain.RewardCalculator;
import com.keepsense.actions.domain.RewardLevel;
import com.keepsense.settings.SettingsFacade;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Сумма премии по 5.7: проценты levels, множитель удержания, ограничение max_bonus_pct. */
class RewardCalculationTest {

    private static SettingsFacade.RewardSettings settings(
            String s, String m, String l, String max, String multiplier) {
        return new SettingsFacade.RewardSettings(
                new BigDecimal(s),
                new BigDecimal(m),
                new BigDecimal(l),
                new BigDecimal(max),
                new BigDecimal(multiplier),
                new BigDecimal("20000"));
    }

    private static final SettingsFacade.RewardSettings DEFAULTS =
            settings("5", "10", "15", "30", "1.0");

    @Test
    @DisplayName("Проценты уровней S/M/L берутся из настроек организации")
    void percentPerLevelFromSettings() {
        assertThat(RewardCalculator.percentFor(RewardLevel.S, DEFAULTS)).isEqualByComparingTo("5");
        assertThat(RewardCalculator.percentFor(RewardLevel.M, DEFAULTS)).isEqualByComparingTo("10");
        assertThat(RewardCalculator.percentFor(RewardLevel.L, DEFAULTS)).isEqualByComparingTo("15");
        SettingsFacade.RewardSettings custom = settings("7", "12", "18", "40", "1.0");
        assertThat(RewardCalculator.percentFor(RewardLevel.L, custom)).isEqualByComparingTo("18");
    }

    @Test
    @DisplayName("Сумма = оклад × процент уровня")
    void amountIsSalaryTimesPercent() {
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.S, DEFAULTS, false))
                .isEqualByComparingTo("3000.00");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.M, DEFAULTS, false))
                .isEqualByComparingTo("6000.00");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.L, DEFAULTS, false))
                .isEqualByComparingTo("9000.00");
    }

    @Test
    @DisplayName("Множитель удержания применяется только для RETAIN_PRIORITY")
    void retentionMultiplierOnlyForRetainPriority() {
        SettingsFacade.RewardSettings withMultiplier = settings("5", "10", "15", "30", "1.5");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.M, withMultiplier, false))
                .isEqualByComparingTo("6000.00");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.M, withMultiplier, true))
                .isEqualByComparingTo("9000.00");
    }

    @Test
    @DisplayName("Сумма ограничена max_bonus_pct от оклада")
    void amountCappedByMaxBonusPct() {
        SettingsFacade.RewardSettings capped = settings("5", "10", "15", "10", "1.0");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.L, capped, false))
                .isEqualByComparingTo("6000.00");
        assertThat(RewardCalculator.cap(new BigDecimal("60000"), capped)).isEqualByComparingTo("6000.00");
    }

    @Test
    @DisplayName("Множитель и ограничение вместе: предел побеждает")
    void multiplierThenCap() {
        SettingsFacade.RewardSettings capped = settings("5", "10", "15", "20", "1.5");
        // 15% × 1.5 = 22.5% оклада, но предел 20% — сумма 12000 при окладе 60000
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.L, capped, true))
                .isEqualByComparingTo("12000.00");
    }

    @Test
    @DisplayName("Округление до копеек: половина вверх")
    void amountRoundedToKopecks() {
        assertThat(RewardCalculator.amount(new BigDecimal("33333.33"), RewardLevel.M, DEFAULTS, false))
                .isEqualByComparingTo("3333.33");
        assertThat(RewardCalculator.amount(new BigDecimal("1000"), RewardLevel.S, settings("3.33", "10", "15", "30", "1.0"), false))
                .isEqualByComparingTo("33.30");
    }

    @Test
    @DisplayName("Без оклада сумму посчитать нельзя")
    void nullSalaryNotAllowed() {
        assertThatThrownBy(() -> RewardCalculator.amount(null, RewardLevel.S, DEFAULTS, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Нулевой оклад даёт нулевую премию, а не ошибку")
    void zeroSalaryGivesZero() {
        assertThat(RewardCalculator.amount(BigDecimal.ZERO, RewardLevel.L, DEFAULTS, true))
                .isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Множитель ниже 1.0 не уменьшает премию (диапазон настройки 1.0–1.5)")
    void multiplierBelowOneIgnored() {
        SettingsFacade.RewardSettings odd = settings("5", "10", "15", "30", "0.5");
        assertThat(RewardCalculator.amount(new BigDecimal("60000"), RewardLevel.M, odd, true))
                .isEqualByComparingTo("6000.00");
    }
}