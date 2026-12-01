package com.keepsense.analytics.service;

import com.keepsense.audit.AuditFacade;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.analytics.api.AuditEntryDto;
import com.keepsense.shared.web.PageResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Журнал аудита (FR-AUD-2): только чтение, фильтры по событию, пользователю, объекту и периоду. */
@Service
@Transactional(readOnly = true)
public class AuditQueryService {

    private final AuditFacade auditFacade;
    private final IdentityFacade identityFacade;

    public AuditQueryService(AuditFacade auditFacade, IdentityFacade identityFacade) {
        this.auditFacade = auditFacade;
        this.identityFacade = identityFacade;
    }

    public PageResponse<AuditEntryDto> search(
            UUID organizationId,
            String eventType,
            UUID actorId,
            String objectType,
            Instant from,
            Instant to,
            Pageable pageable) {
        Page<AuditFacade.AuditEntry> page =
                auditFacade.search(organizationId, eventType, actorId, objectType, from, to, pageable);
        Map<UUID, String> names = actorNames(organizationId, page.getContent());
        return PageResponse.of(page, entry -> new AuditEntryDto(
                entry.id(),
                entry.at(),
                entry.actorId(),
                entry.actorId() == null ? null : names.get(entry.actorId()),
                entry.eventType(),
                entry.objectType(),
                entry.objectId(),
                entry.details(),
                entry.ip()));
    }

    private Map<UUID, String> actorNames(UUID organizationId, List<AuditFacade.AuditEntry> entries) {
        List<UUID> ids = new ArrayList<>();
        for (AuditFacade.AuditEntry entry : entries) {
            if (entry.actorId() != null && !ids.contains(entry.actorId())) {
                ids.add(entry.actorId());
            }
        }
        Map<UUID, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (IdentityFacade.UserInfo user : identityFacade.usersByIds(organizationId, ids)) {
            names.put(user.userId(), user.email());
        }
        return names;
    }
}
