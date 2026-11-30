package com.keepsense.signals.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.signals.api.AbsenceDto;
import com.keepsense.signals.api.RatingDto;
import com.keepsense.signals.api.TimeEntryDto;
import com.keepsense.signals.domain.Absence;
import com.keepsense.signals.domain.ManagerRating;
import com.keepsense.signals.domain.TimeEntry;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Маппинг сущностей сигналов в DTO: сущности из API не возвращаются (правило 5). */
@Component
public class SignalsMapper {

    private final OrgFacade orgFacade;
    private final ProjectsFacade projectsFacade;

    public SignalsMapper(OrgFacade orgFacade, ProjectsFacade projectsFacade) {
        this.orgFacade = orgFacade;
        this.projectsFacade = projectsFacade;
    }

    public Map<UUID, String> employeeNames(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, employeeIds)) {
            names.put(employee.id(), employee.fullName());
        }
        return names;
    }

    public List<TimeEntryDto> toTimeEntryDtos(UUID organizationId, List<TimeEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        Set<UUID> employeeIds = new LinkedHashSet<>();
        Set<UUID> taskIds = new LinkedHashSet<>();
        for (TimeEntry entry : entries) {
            employeeIds.add(entry.getEmployeeId());
            if (entry.getTaskId() != null) {
                taskIds.add(entry.getTaskId());
            }
        }
        Map<UUID, String> names = employeeNames(organizationId, employeeIds);
        Map<UUID, String> taskTitles = new HashMap<>();
        for (ProjectsFacade.TaskInfo task : projectsFacade.findTasks(organizationId, taskIds)) {
            taskTitles.put(task.id(), task.title());
        }
        return entries.stream()
                .map(entry -> new TimeEntryDto(
                        entry.getId(),
                        entry.getEmployeeId(),
                        names.get(entry.getEmployeeId()),
                        entry.getDate(),
                        entry.getHours() == null ? null : entry.getHours().doubleValue(),
                        entry.getSource().name(),
                        entry.getTaskId(),
                        entry.getTaskId() == null ? null : taskTitles.get(entry.getTaskId()),
                        entry.getCreatedAt(),
                        entry.getUpdatedAt(),
                        entry.getVersion() == null ? 0L : entry.getVersion()))
                .toList();
    }

    public TimeEntryDto toTimeEntryDto(UUID organizationId, TimeEntry entry) {
        return toTimeEntryDtos(organizationId, List.of(entry)).get(0);
    }

    public List<AbsenceDto> toAbsenceDtos(UUID organizationId, List<Absence> absences) {
        if (absences == null || absences.isEmpty()) {
            return List.of();
        }
        Set<UUID> employeeIds = new LinkedHashSet<>();
        for (Absence absence : absences) {
            employeeIds.add(absence.getEmployeeId());
        }
        Map<UUID, String> names = employeeNames(organizationId, employeeIds);
        return absences.stream()
                .map(absence -> new AbsenceDto(
                        absence.getId(),
                        absence.getEmployeeId(),
                        names.get(absence.getEmployeeId()),
                        absence.getDateFrom(),
                        absence.getDateTo(),
                        absence.getType().name(),
                        absence.getCreatedAt(),
                        absence.getUpdatedAt(),
                        absence.getVersion() == null ? 0L : absence.getVersion()))
                .toList();
    }

    public AbsenceDto toAbsenceDto(UUID organizationId, Absence absence) {
        return toAbsenceDtos(organizationId, List.of(absence)).get(0);
    }

    public List<RatingDto> toRatingDtos(UUID organizationId, List<ManagerRating> ratings) {
        if (ratings == null || ratings.isEmpty()) {
            return List.of();
        }
        Set<UUID> employeeIds = new LinkedHashSet<>();
        for (ManagerRating rating : ratings) {
            employeeIds.add(rating.getEmployeeId());
        }
        Map<UUID, String> names = employeeNames(organizationId, employeeIds);
        return ratings.stream()
                .map(rating -> new RatingDto(
                        rating.getEmployeeId(),
                        names.get(rating.getEmployeeId()),
                        rating.getPeriod(),
                        (int) rating.getRating(),
                        rating.getComment(),
                        rating.getUpdatedAt()))
                .toList();
    }
}
