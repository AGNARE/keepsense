package com.keepsense.analytics.api;

import com.keepsense.analytics.service.BusinessMetricsService;
import com.keepsense.analytics.service.ProductMetricsService;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Метрики продукта и бизнеса (D-101, раздел 8.7). */
@RestController
@RequestMapping("/api/v1/metrics")
public class MetricsController {

    private final ProductMetricsService productMetricsService;
    private final BusinessMetricsService businessMetricsService;

    public MetricsController(
            ProductMetricsService productMetricsService, BusinessMetricsService businessMetricsService) {
        this.productMetricsService = productMetricsService;
        this.businessMetricsService = businessMetricsService;
    }

    @GetMapping("/product")
    @PreAuthorize("hasAuthority('metrics.read')")
    public MetricsResponse product(
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to) {
        return productMetricsService.product(from, to);
    }

    @GetMapping("/business")
    @PreAuthorize("hasAuthority('metrics.read')")
    public MetricsResponse business(
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate to) {
        return businessMetricsService.business(from, to);
    }
}
