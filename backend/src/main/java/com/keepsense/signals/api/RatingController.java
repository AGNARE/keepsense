package com.keepsense.signals.api;

import com.keepsense.signals.service.ManagerRatingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Оценка руководителя за месяц (FR-SIG-4, раздел 8.4): только своя команда. */
@RestController
@RequestMapping("/api/v1/ratings")
@PreAuthorize("hasAuthority('rating.write')")
public class RatingController {

    private final ManagerRatingService managerRatingService;

    public RatingController(ManagerRatingService managerRatingService) {
        this.managerRatingService = managerRatingService;
    }

    public record RatingItem(UUID employeeId, Integer rating, String comment) {}

    public record SaveRatingsRequest(@NotBlank String period, @NotEmpty List<RatingItem> items) {}

    @GetMapping
    public List<RatingDto> list(@RequestParam(name = "period", required = false) String period) {
        return managerRatingService.list(period);
    }

    @PutMapping
    public List<RatingDto> save(@Valid @RequestBody SaveRatingsRequest request) {
        List<ManagerRatingService.Item> items = request.items().stream()
                .map(item -> new ManagerRatingService.Item(item.employeeId(), item.rating(), item.comment()))
                .toList();
        return managerRatingService.save(request.period(), items);
    }
}
