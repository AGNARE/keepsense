package com.keepsense.analytics.api;

import java.util.List;
import java.util.Map;

/**
 * Ответ метрик (D-101): {@code value} — число, строка или карта деталей; {@code note} объясняет, почему значение
 * пустое (данных мало — не выдумываем).
 */
public record MetricsResponse(String from, String to, List<MetricDto> metrics) {

    public record MetricDto(
            String id, String title, Object value, String unit, Map<String, Object> details, String note) {}
}
