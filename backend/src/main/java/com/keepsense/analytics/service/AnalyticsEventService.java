package com.keepsense.analytics.service;

import com.keepsense.analytics.api.EventsRequest;
import com.keepsense.analytics.domain.AnalyticsEvent;
import com.keepsense.analytics.repo.AnalyticsEventRepository;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Приём клиентских событий (D-101): до 50 за запрос, имена — закрытый перечень, {@code route} и {@code properties}
 * проверяются. Сервер дополняет {@code user_id}, {@code role}, {@code organization_id} и {@code at}.
 */
@Service
@Transactional
public class AnalyticsEventService {

    /** Разрешённые имена событий (D-101). */
    public static final Set<String> ALLOWED_NAMES = Set.of(
            "page_view",
            "click",
            "scenario_step",
            "action_proposed",
            "action_decided",
            "import_finished",
            "survey_submitted");

    private static final int MAX_EVENTS = 50;
    private static final int MAX_NAME = 60;
    private static final int MAX_ROUTE = 300;
    private static final int MAX_SESSION = 100;

    private final AnalyticsEventRepository events;
    private final CurrentUserProvider currentUserProvider;

    public AnalyticsEventService(AnalyticsEventRepository events, CurrentUserProvider currentUserProvider) {
        this.events = events;
        this.currentUserProvider = currentUserProvider;
    }

    public record AcceptedResponse(int accepted) {}

    public int record(EventsRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        if (request == null || request.events() == null || request.events().isEmpty()) {
            throw ApiException.validation("events", "Передайте хотя бы одно событие");
        }
        if (request.events().size() > MAX_EVENTS) {
            throw ApiException.validation("events", "Не больше " + MAX_EVENTS + " событий за запрос");
        }
        List<AnalyticsEvent> toSave = new ArrayList<>();
        Instant now = Instant.now();
        for (EventsRequest.EventItem item : request.events()) {
            if (item == null || item.name() == null || item.name().isBlank()) {
                throw ApiException.validation("name", "У события должно быть имя");
            }
            String name = item.name().trim();
            if (name.length() > MAX_NAME || !ALLOWED_NAMES.contains(name)) {
                throw ApiException.validation(
                        "name", "Недопустимое имя события. Разрешены: " + String.join(", ", ALLOWED_NAMES));
            }
            if (item.route() != null && item.route().length() > MAX_ROUTE) {
                throw ApiException.validation("route", "Слишком длинный путь: максимум " + MAX_ROUTE + " символов");
            }
            if (item.sessionId() != null && item.sessionId().length() > MAX_SESSION) {
                throw ApiException.validation("sessionId", "Слишком длинный идентификатор сессии");
            }
            if (item.properties() != null && !item.properties().isNull() && !item.properties().isObject()) {
                throw ApiException.validation("properties", "Ожидается объект свойств");
            }
            AnalyticsEvent event = new AnalyticsEvent();
            event.setOrganizationId(principal.organizationId());
            event.setUserId(principal.userId());
            event.setRole(principal.role().name());
            event.setName(name);
            event.setRoute(item.route());
            event.setSessionId(item.sessionId());
            event.setProperties(item.properties());
            event.setAt(item.at() == null ? now : item.at());
            toSave.add(event);
        }
        events.saveAll(toSave);
        return toSave.size();
    }
}
