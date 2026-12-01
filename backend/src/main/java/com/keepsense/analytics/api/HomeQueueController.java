package com.keepsense.analytics.api;

import com.keepsense.analytics.service.HomeQueueService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** «Моя очередь» (FR-HOME-1). Доступ — любой аутентифицированный пользователь, состав зависит от роли. */
@RestController
@RequestMapping("/api/v1/home")
public class HomeQueueController {

    private final HomeQueueService homeQueueService;

    public HomeQueueController(HomeQueueService homeQueueService) {
        this.homeQueueService = homeQueueService;
    }

    @GetMapping("/queue")
    public HomeQueueDto queue() {
        return homeQueueService.queue();
    }
}
