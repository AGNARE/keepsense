package com.keepsense.shared.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** History API fallback: любой «человеческий» маршрут SPA отдаёт index.html, файлы — из статики. */
@Controller
public class SpaForwardController {

    @GetMapping({
        "/app",
        "/app/",
        "/app/{p1:[^.]*}",
        "/app/{p1:[^.]*}/{p2:[^.]*}",
        "/app/{p1:[^.]*}/{p2:[^.]*}/{p3:[^.]*}",
        "/app/{p1:[^.]*}/{p2:[^.]*}/{p3:[^.]*}/{p4:[^.]*}"
    })
    public String forward() {
        return "forward:/app/index.html";
    }
}
