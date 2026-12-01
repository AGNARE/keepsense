package com.keepsense.analytics.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;

/** {@code POST /events}: пакет клиентских событий (D-101, до 50 за запрос). */
public record EventsRequest(List<EventItem> events) {

    public record EventItem(String name, String route, JsonNode properties, String sessionId, Instant at) {}
}
