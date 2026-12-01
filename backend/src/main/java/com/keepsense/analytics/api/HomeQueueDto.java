package com.keepsense.analytics.api;

import java.util.List;

/**
 * {@code GET /home/queue} (FR-HOME-1, ТЗ 10.5): очередь роли — блоки конкретных действий со ссылками.
 *
 * <p>Каждый элемент ведёт в сущность; блок содержит не больше 10 элементов, а {@code count} — полное число
 * (оно же попадает в счётчики меню, FR-HOME-2). Пустой блок отдаётся с {@code items: []} — фронтенд покажет
 * «Всё разобрано».
 */
public record HomeQueueDto(String role, List<KpiDto> kpis, List<BlockDto> blocks) {

    /** Полоса KPI вверху экрана: значение — строка, готовая к показу. */
    public record KpiDto(String label, String value, String hint) {}

    public record BlockDto(String id, String title, long count, String allTo, List<ItemDto> items) {}

    public record ItemDto(String kind, String title, String subtitle, String to, BadgeDto badge, String meta) {}

    /** Метка с тоном для дизайн-системы: {@code danger|warning|success|info|neutral}. */
    public record BadgeDto(String label, String tone) {}
}
