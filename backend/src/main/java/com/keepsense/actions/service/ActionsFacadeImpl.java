package com.keepsense.actions.service;

import com.keepsense.actions.ActionsFacade;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.repo.ExitEventRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.ports.ActiveActionPort;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Порт «есть активное действие» для радара рисков (FR-RSK-4) и витрина счётчиков модуля для будущей
 * «Моей очереди» (M5). Реализует одновременно {@link ActiveActionPort} и {@link ActionsFacade}.
 */
@Service
@Transactional(readOnly = true)
public class ActionsFacadeImpl implements ActionsFacade, ActiveActionPort {

    private static final List<ActionStatus> ACTIVE = List.of(ActionStatus.PROPOSED, ActionStatus.APPROVED);

    private final HrActionRepository actions;
    private final ExitEventRepository exitEvents;
    private final OrgFacade orgFacade;

    public ActionsFacadeImpl(
            HrActionRepository actions, ExitEventRepository exitEvents, OrgFacade orgFacade) {
        this.actions = actions;
        this.exitEvents = exitEvents;
        this.orgFacade = orgFacade;
    }

    @Override
    public Set<UUID> withActiveAction(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(actions.findEmployeeIdsWithStatusIn(organizationId, ACTIVE, employeeIds));
    }

    @Override
    public long countProposed(UUID organizationId) {
        return actions.countByOrganizationIdAndStatus(organizationId, ActionStatus.PROPOSED);
    }

    @Override
    public long countOverdue(UUID organizationId) {
        return actions.countByOrganizationIdAndStatusAndDueDateBefore(organizationId, ActionStatus.APPROVED, today(organizationId));
    }

    @Override
    public long countActiveForEmployee(UUID organizationId, UUID employeeId) {
        return actions.findByOrganizationIdAndEmployeeIdAndStatusIn(organizationId, employeeId, ACTIVE).size();
    }

    @Override
    public boolean hasExit(UUID organizationId, UUID employeeId) {
        return exitEvents.existsByOrganizationIdAndEmployeeId(organizationId, employeeId);
    }

    private LocalDate today(UUID organizationId) {
        return LocalDate.now(ZoneId.of(orgFacade.organization(organizationId).timezone()));
    }
}