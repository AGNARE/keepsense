package com.keepsense.identity.api;

import com.keepsense.identity.service.MeService;
import com.keepsense.shared.security.CurrentUserProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/me} — единственный источник прав клиента (UX-3, раздел 8.8). */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final MeService meService;
    private final CurrentUserProvider currentUserProvider;

    public MeController(MeService meService, CurrentUserProvider currentUserProvider) {
        this.meService = meService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public MeResponse me() {
        return meService.build(currentUserProvider.require());
    }
}
