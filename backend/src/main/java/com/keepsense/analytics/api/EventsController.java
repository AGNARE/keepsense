package com.keepsense.analytics.api;

import com.keepsense.analytics.service.AnalyticsEventService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Приём клиентской аналитики (D-101, раздел 8.7). Сервер дополняет пользователя, роль и организацию. */
@RestController
@RequestMapping("/api/v1/events")
public class EventsController {

    private final AnalyticsEventService analyticsEventService;

    public EventsController(AnalyticsEventService analyticsEventService) {
        this.analyticsEventService = analyticsEventService;
    }

    @PostMapping
    public AnalyticsEventService.AcceptedResponse accept(@RequestBody EventsRequest request) {
        return new AnalyticsEventService.AcceptedResponse(analyticsEventService.record(request));
    }
}
