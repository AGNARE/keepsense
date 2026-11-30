package com.keepsense.actions.api;

import com.keepsense.actions.service.OutcomeSummaryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** «Результаты мер» (FR-OUT-3, раздел 8.6): только {@code metrics.read} (OWNER/HR). */
@RestController
@RequestMapping("/api/v1/outcomes")
public class OutcomesController {

    private final OutcomeSummaryService outcomeSummaryService;

    public OutcomesController(OutcomeSummaryService outcomeSummaryService) {
        this.outcomeSummaryService = outcomeSummaryService;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('metrics.read')")
    public OutcomeSummaryDto summary(
            @RequestParam(name = "period", required = false, defaultValue = "6") Integer periodMonths) {
        return outcomeSummaryService.summary(periodMonths);
    }
}