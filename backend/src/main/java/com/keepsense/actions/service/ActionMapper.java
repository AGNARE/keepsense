package com.keepsense.actions.service;

import com.keepsense.actions.api.ActionDetailDto;
import com.keepsense.actions.api.ActionDto;
import com.keepsense.actions.api.ActionEventDto;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.domain.HrActionEvent;
import com.keepsense.actions.domain.RetentionMeasureType;
import com.keepsense.actions.repo.RetentionMeasureTypeRepository;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.org.OrgFacade;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Сборка DTO действия под роль (6.6 «DTO под роль», FR-ACT-11).
 *
 * <p>{@link View#FULL} — HR и владелец (суммы, основание, решение целиком); {@link View#TEAM} — руководитель
 * команды (всё, кроме сумм, BR-ACT-4); {@link View#EMPLOYEE} — сам сотрудник (только свои поощрения, без
 * основания, риска и служебных комментариев).
 */
@Component
public class ActionMapper {

    public enum View {
        FULL,
        TEAM,
        EMPLOYEE
    }

    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final RetentionMeasureTypeRepository measureTypeRepository;

    public ActionMapper(
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            RetentionMeasureTypeRepository measureTypeRepository) {
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.measureTypeRepository = measureTypeRepository;
    }

    public ActionDetailDto toDetail(HrAction action, List<HrActionEvent> events, View view, LocalDate today) {
        return new ActionDetailDto(toDto(action, view, today), toEventDtos(events));
    }

    public ActionDto toDto(HrAction action, View view, LocalDate today) {
        return toDtos(List.of(action), view, today).getFirst();
    }

    public List<ActionDto> toDtos(List<HrAction> actions, View view, LocalDate today) {
        if (actions.isEmpty()) {
            return List.of();
        }
        UUID organizationId = actions.getFirst().getOrganizationId();
        Map<UUID, String> employeeNames = employeeNames(actions, organizationId);
        Map<UUID, String> userNames = userNames(actions, employeeNames);
        Map<UUID, RetentionMeasureType> measureTypes = measureTypes(organizationId);

        List<ActionDto> result = new ArrayList<>(actions.size());
        for (HrAction action : actions) {
            result.add(map(action, view, today, employeeNames, userNames, measureTypes));
        }
        return result;
    }

    public List<ActionEventDto> toEventDtos(List<HrActionEvent> events) {
        if (events.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> userNames = new HashMap<>();
        Set<UUID> userIds = new HashSet<>();
        for (HrActionEvent event : events) {
            if (event.getActorId() != null) {
                userIds.add(event.getActorId());
            }
        }
        if (!userIds.isEmpty()) {
            Map<UUID, UUID> userToEmployee = new HashMap<>();
            UUID organizationId = events.getFirst().getOrganizationId();
            for (IdentityFacade.UserInfo user : identityFacade.usersByIds(organizationId, userIds)) {
                userToEmployee.put(user.userId(), user.employeeId());
                userNames.put(user.userId(), user.email());
            }
            Set<UUID> employeeIds = new HashSet<>(userToEmployee.values());
            Map<UUID, String> names = new HashMap<>();
            for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, employeeIds)) {
                names.put(employee.id(), employee.fullName());
            }
            userToEmployee.forEach((userId, employeeId) -> {
                String name = names.get(employeeId);
                if (name != null) {
                    userNames.put(userId, name);
                }
            });
        }
        List<ActionEventDto> result = new ArrayList<>(events.size());
        for (HrActionEvent event : events) {
            result.add(new ActionEventDto(
                    event.getId(),
                    event.getType().name(),
                    event.getType().titleRu(),
                    event.getActorId(),
                    event.getActorId() == null ? null : userNames.get(event.getActorId()),
                    event.getFromStatus() == null ? null : event.getFromStatus().name(),
                    event.getToStatus() == null ? null : event.getToStatus().name(),
                    event.getPayload(),
                    event.getAt()));
        }
        return result;
    }

    private ActionDto map(
            HrAction action,
            View view,
            LocalDate today,
            Map<UUID, String> employeeNames,
            Map<UUID, String> userNames,
            Map<UUID, RetentionMeasureType> measureTypes) {
        RetentionMeasureType measureType =
                action.getMeasureTypeId() == null ? null : measureTypes.get(action.getMeasureTypeId());
        boolean overdue = today != null && action.isOverdue(today);

        if (view == View.EMPLOYEE) {
            // FR-ACT-11: только свои поощрения, без основания, риска и служебных комментариев.
            return new ActionDto(
                    action.getId(),
                    action.getEmployeeId(),
                    null,
                    action.getType().name(),
                    null,
                    null,
                    action.getTitle(),
                    action.getDescription(),
                    null,
                    null,
                    null,
                    null,
                    action.getDueDate(),
                    action.getRewardLevel() == null ? null : action.getRewardLevel().name(),
                    action.getAmount(),
                    action.getCurrency(),
                    action.getStatus().name(),
                    null,
                    null,
                    null,
                    null,
                    action.getOutcome() == null ? null : action.getOutcome().name(),
                    null,
                    action.getDoneAt(),
                    false,
                    false,
                    null,
                    null,
                    action.getCreatedAt(),
                    action.getUpdatedAt(),
                    false);
        }

        boolean withMoney = view == View.FULL;
        return new ActionDto(
                action.getId(),
                action.getEmployeeId(),
                employeeNames.get(action.getEmployeeId()),
                action.getType().name(),
                measureType == null ? null : measureType.getCode(),
                measureType == null ? null : measureType.getTitle(),
                action.getTitle(),
                action.getDescription(),
                action.getProposedBy(),
                userNames.get(action.getProposedBy()),
                action.getResponsibleId(),
                action.getResponsibleId() == null ? null : employeeNames.get(action.getResponsibleId()),
                action.getDueDate(),
                action.getRewardLevel() == null ? null : action.getRewardLevel().name(),
                withMoney ? action.getAmount() : null,
                withMoney ? action.getCurrency() : null,
                action.getStatus().name(),
                action.getDecidedBy(),
                action.getDecidedBy() == null ? null : userNames.get(action.getDecidedBy()),
                action.getDecidedAt(),
                action.getDecisionComment(),
                action.getOutcome() == null ? null : action.getOutcome().name(),
                action.getOutcomeComment(),
                action.getDoneAt(),
                action.isOverBudget(),
                action.isSelfApproved(),
                action.getBasis(),
                withMoney ? action.getBudgetId() : null,
                action.getCreatedAt(),
                action.getUpdatedAt(),
                overdue);
    }

    private Map<UUID, String> employeeNames(List<HrAction> actions, UUID organizationId) {
        Set<UUID> employeeIds = new HashSet<>();
        for (HrAction action : actions) {
            employeeIds.add(action.getEmployeeId());
            if (action.getResponsibleId() != null) {
                employeeIds.add(action.getResponsibleId());
            }
        }
        Map<UUID, String> names = new HashMap<>();
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, employeeIds)) {
            names.put(employee.id(), employee.fullName());
        }
        return names;
    }

    private Map<UUID, String> userNames(List<HrAction> actions, Map<UUID, String> employeeNames) {
        Set<UUID> userIds = new HashSet<>();
        for (HrAction action : actions) {
            userIds.add(action.getProposedBy());
            if (action.getDecidedBy() != null) {
                userIds.add(action.getDecidedBy());
            }
        }
        userIds.removeIf(Objects::isNull);
        if (userIds.isEmpty()) {
            return Map.of();
        }
        UUID organizationId = actions.getFirst().getOrganizationId();
        Map<UUID, String> names = new HashMap<>();
        Map<UUID, UUID> userToEmployee = new HashMap<>();
        for (IdentityFacade.UserInfo user : identityFacade.usersByIds(organizationId, userIds)) {
            userToEmployee.put(user.userId(), user.employeeId());
            names.put(user.userId(), user.email());
        }
        Map<UUID, String> extraEmployeeNames = new HashMap<>();
        Set<UUID> unknownEmployees = new HashSet<>();
        for (UUID employeeId : userToEmployee.values()) {
            if (!employeeNames.containsKey(employeeId)) {
                unknownEmployees.add(employeeId);
            }
        }
        if (!unknownEmployees.isEmpty()) {
            for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, unknownEmployees)) {
                extraEmployeeNames.put(employee.id(), employee.fullName());
            }
        }
        userToEmployee.forEach((userId, employeeId) -> {
            String name = employeeNames.getOrDefault(employeeId, extraEmployeeNames.get(employeeId));
            if (name != null) {
                names.put(userId, name);
            }
        });
        return names;
    }

    private Map<UUID, RetentionMeasureType> measureTypes(UUID organizationId) {
        Map<UUID, RetentionMeasureType> result = new HashMap<>();
        for (RetentionMeasureType type : measureTypeRepository.findByOrganizationIdOrderBySortAsc(organizationId)) {
            result.put(type.getId(), type);
        }
        return result;
    }
}