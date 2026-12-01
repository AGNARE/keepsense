package com.keepsense.oneonone.api;

import com.keepsense.oneonone.service.OneOnOneService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Встречи 1:1 (раздел 8.4 ТЗ). Логика — в {@link OneOnOneService}. */
@RestController
@RequestMapping("/api/v1/one-on-ones")
public class OneOnOneController {

    private final OneOnOneService oneOnOneService;

    public OneOnOneController(OneOnOneService oneOnOneService) {
        this.oneOnOneService = oneOnOneService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('oneonone.read')")
    public List<OneOnOneDto> list(
            @RequestParam(name = "scope", required = false, defaultValue = "mine") String scope) {
        return oneOnOneService.list(scope);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('oneonone.manage')")
    public ResponseEntity<OneOnOneDto> create(@RequestBody CreateOneOnOneRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(oneOnOneService.create(request));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('oneonone.manage')")
    public OneOnOneDto complete(
            @PathVariable UUID id, @RequestBody(required = false) CompleteOneOnOneRequest request) {
        return oneOnOneService.complete(id, request == null ? null : request.notes());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('oneonone.manage')")
    public OneOnOneDto cancel(@PathVariable UUID id) {
        return oneOnOneService.cancel(id);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('oneonone.manage')")
    public OneOnOneDto update(@PathVariable UUID id, @RequestBody UpdateOneOnOneRequest request) {
        return oneOnOneService.update(id, request);
    }
}
