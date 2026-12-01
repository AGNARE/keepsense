package com.keepsense.analytics.api;

import com.keepsense.analytics.service.AuditQueryService;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Журнал аудита (раздел 8.7, FR-AUD-2). */
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditQueryService auditQueryService;
    private final CurrentUserProvider currentUserProvider;

    public AuditController(AuditQueryService auditQueryService, CurrentUserProvider currentUserProvider) {
        this.auditQueryService = auditQueryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('audit.read')")
    public PageResponse<AuditEntryDto> search(
            @RequestParam(name = "eventType", required = false) String eventType,
            @RequestParam(name = "actorId", required = false) UUID actorId,
            @RequestParam(name = "objectType", required = false) String objectType,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant to,
            @RequestParam(name = "page", required = false) Integer page,
            @RequestParam(name = "size", required = false) Integer size,
            @RequestParam(name = "sort", required = false) String sort) {
        AuthPrincipal principal = currentUserProvider.require();
        PageQuery query = PageQuery.of(page, size, sort, Sort.by(Sort.Direction.DESC, "at"));
        return auditQueryService.search(
                principal.organizationId(), eventType, actorId, objectType, from, to, query.toPageable());
    }
}
