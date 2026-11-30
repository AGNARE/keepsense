package com.keepsense.actions.api;

import com.keepsense.actions.service.ActionTypesService;
import com.keepsense.shared.security.CurrentUserProvider;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Справочник типовых мер удержания (раздел 8.6: доступ — любой аутентифицированный). */
@RestController
@RequestMapping("/api/v1/action-types")
public class ActionTypeController {

    private final ActionTypesService actionTypesService;
    private final CurrentUserProvider currentUserProvider;

    public ActionTypeController(
            ActionTypesService actionTypesService, CurrentUserProvider currentUserProvider) {
        this.actionTypesService = actionTypesService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<ActionTypeDto> list() {
        return actionTypesService.list(currentUserProvider.requireOrganizationId());
    }
}