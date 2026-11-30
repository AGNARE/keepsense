package com.keepsense.actions.api;

import com.keepsense.actions.service.BudgetService;
import com.keepsense.shared.security.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Бюджет мотивации: лимит, резерв, расход и остаток (раздел 8.6, FR-BUD-1/2). */
@RestController
@RequestMapping("/api/v1/budgets")
public class BudgetController {

    private final BudgetService budgetService;
    private final CurrentUserProvider currentUserProvider;

    public BudgetController(BudgetService budgetService, CurrentUserProvider currentUserProvider) {
        this.budgetService = budgetService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('budget.read')")
    public List<BudgetDto> list() {
        return budgetService.list(currentUserProvider.requireOrganizationId());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('budget.manage')")
    public org.springframework.http.ResponseEntity<BudgetDto> create(@Valid @RequestBody BudgetRequest request) {
        BudgetDto created = budgetService.create(
                currentUserProvider.requireOrganizationId(), request, currentUserProvider.requireUserId());
        return org.springframework.http.ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('budget.manage')")
    public BudgetDto update(@PathVariable UUID id, @Valid @RequestBody BudgetRequest request) {
        return budgetService.update(
                currentUserProvider.requireOrganizationId(), id, request, currentUserProvider.requireUserId());
    }
}