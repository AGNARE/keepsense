package com.keepsense.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.EnumSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * FR-NTF-2: для каждого значения {@link NotificationType} есть отправка. Реестр сверяется с enum, а классы
 * производителей — с реестром: если тип объявлен и не отправляется, тест падает.
 */
class NotificationCatalogTest {

    @Test
    @DisplayName("Реестр покрывает ровно все значения NotificationType (FR-NTF-2)")
    void registryCoversEveryType_FR_NTF_2() {
        assertThat(NotificationCatalog.types())
                .containsExactlyInAnyOrderElementsOf(EnumSet.allOf(NotificationType.class));
        assertThat(NotificationCatalog.entries()).hasSize(NotificationType.values().length);
        for (NotificationType type : NotificationType.values()) {
            assertThat(NotificationCatalog.entry(type)).as("реестр для %s", type).isNotNull();
        }
    }

    @Test
    @DisplayName("У каждого типа есть производитель, и этот класс существует (FR-NTF-2)")
    void everyProducerExists_FR_NTF_2() {
        for (NotificationCatalog.Entry entry : NotificationCatalog.entries().values()) {
            String className = entry.producer().split("#")[0];
            assertThat(entry.producer()).isNotBlank();
            assertThatCode(() -> Class.forName(className))
                    .as("производитель %s", entry.producer())
                    .doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("У каждого типа есть получатель, ссылка и заголовок по умолчанию (FR-NTF-3)")
    void everyTypeHasLinkAndTitle_FR_NTF_3() {
        for (NotificationType type : NotificationType.values()) {
            assertThat(type.recipient()).as("получатель %s", type).isNotNull();
            assertThat(type.linkTemplate()).as("ссылка %s", type).startsWith("/");
            assertThat(type.defaultTitle()).as("заголовок %s", type).isNotBlank();
        }
    }

    @Test
    @DisplayName("Ссылка подставляет идентификатор и остаётся постоянной (UX-6)")
    void linkIsPermanent() {
        assertThat(NotificationType.ACTION_APPROVED.link("42")).isEqualTo("/actions/42");
        assertThat(NotificationType.PULSE_ROUND_OPENED.link("r-1")).isEqualTo("/surveys/r-1");
        assertThat(NotificationType.RATING_REQUIRED.link("2026-10")).isEqualTo("/ratings?period=2026-10");
        assertThat(NotificationType.BUDGET_EXCEEDED.link()).isEqualTo("/system/budget");
    }
}
