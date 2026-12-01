package com.keepsense.signals.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import com.keepsense.signals.api.TimeEntryDto;
import com.keepsense.signals.domain.TimeEntry;
import com.keepsense.signals.domain.TimeEntrySource;
import com.keepsense.signals.repo.TimeEntryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Учёт часов (FR-SIG-1, FR-SIG-2).
 *
 * <p>Область видимости — scope {@code timeentry.write}: сотрудник вводит свои часы, руководитель — команды,
 * HR — любые. Уникальность «сотрудник + дата + задача» проверяется до вставки, чтобы вернуть понятную
 * ошибку вместо нарушения индекса.
 */
@Service
@Transactional
public class TimeEntryService {

    /** Пустая граница периода означает «без ограничения»: подставляем типобезопасные крайние даты. */
    private static LocalDate fromOrMin(LocalDate value) {
        return value == null ? LocalDate.of(1900, 1, 1) : value;
    }

    private static LocalDate toOrMax(LocalDate value) {
        return value == null ? LocalDate.of(9999, 12, 31) : value;
    }

    private static final BigDecimal MAX_HOURS = new BigDecimal("24");

    private final TimeEntryRepository repository;
    private final AccessPolicy accessPolicy;
    private final ProjectsFacade projectsFacade;
    private final OrgFacade orgFacade;
    private final SignalsMapper mapper;
    private final ApplicationEventPublisher events;

    public TimeEntryService(
            TimeEntryRepository repository,
            AccessPolicy accessPolicy,
            ProjectsFacade projectsFacade,
            OrgFacade orgFacade,
            SignalsMapper mapper,
            ApplicationEventPublisher events) {
        this.repository = repository;
        this.accessPolicy = accessPolicy;
        this.projectsFacade = projectsFacade;
        this.orgFacade = orgFacade;
        this.mapper = mapper;
        this.events = events;
    }

    public record CreateCommand(UUID employeeId, LocalDate date, BigDecimal hours, UUID taskId, TimeEntrySource source) {}

    public record UpdateCommand(BigDecimal hours, UUID taskId, TimeEntrySource source) {}

    @Transactional(readOnly = true)
    public PageResponse<TimeEntryDto> list(
            UUID employeeId, LocalDate from, LocalDate to, PageQuery pageQuery) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        Page<TimeEntry> page;
        if (employeeId != null) {
            accessPolicy.assertCanAccessEmployee(employeeId, Permission.TIMEENTRY_WRITE);
            page = repository.searchByEmployee(user.organizationId(), employeeId, fromOrMin(from), toOrMax(to), pageQuery.toPageable());
        } else {
            Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.TIMEENTRY_WRITE);
            page = repository.searchByEmployees(user.organizationId(), visible, fromOrMin(from), toOrMax(to), pageQuery.toPageable());
        }
        List<TimeEntryDto> items = mapper.toTimeEntryDtos(user.organizationId(), page.getContent());
        return PageResponse.of(items, page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public TimeEntryDto create(CreateCommand command) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        UUID employeeId = command.employeeId() == null ? user.employeeId() : command.employeeId();
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.TIMEENTRY_WRITE);
        if (command.date() == null) {
            throw ApiException.validation("date", "Укажите дату");
        }
        if (command.date().isAfter(today(user.organizationId()))) {
            throw ApiException.validation("date", "Нельзя внести часы на будущую дату");
        }
        BigDecimal hours = normalizeHours(command.hours());
        UUID taskId = validateTask(user.organizationId(), command.taskId());
        assertUnique(user.organizationId(), employeeId, command.date(), taskId);

        TimeEntry entry = new TimeEntry();
        entry.setOrganizationId(user.organizationId());
        entry.setEmployeeId(employeeId);
        entry.setDate(command.date());
        entry.setHours(hours);
        entry.setTaskId(taskId);
        entry.setSource(resolveSource(command.source(), taskId));
        TimeEntry saved = repository.save(entry);
        publish(saved);
        return mapper.toTimeEntryDto(user.organizationId(), saved);
    }

    public TimeEntryDto update(UUID id, UpdateCommand command) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        TimeEntry entry = require(user.organizationId(), id);
        accessPolicy.assertCanAccessEmployee(entry.getEmployeeId(), Permission.TIMEENTRY_WRITE);
        if (command.hours() != null) {
            entry.setHours(normalizeHours(command.hours()));
        }
        if (command.taskId() != null && !command.taskId().equals(entry.getTaskId())) {
            UUID taskId = validateTask(user.organizationId(), command.taskId());
            assertUnique(user.organizationId(), entry.getEmployeeId(), entry.getDate(), taskId);
            entry.setTaskId(taskId);
        }
        if (command.source() != null) {
            entry.setSource(command.source());
        }
        TimeEntry saved = repository.save(entry);
        publish(saved);
        return mapper.toTimeEntryDto(user.organizationId(), saved);
    }

    public void delete(UUID id) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        TimeEntry entry = require(user.organizationId(), id);
        accessPolicy.assertCanAccessEmployee(entry.getEmployeeId(), Permission.TIMEENTRY_WRITE);
        repository.delete(entry);
        publish(entry);
    }

    private TimeEntry require(UUID organizationId, UUID id) {
        return repository
                .findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Запись часов не найдена"));
    }

    private BigDecimal normalizeHours(BigDecimal hours) {
        if (hours == null) {
            throw ApiException.validation("hours", "Укажите количество часов");
        }
        BigDecimal value = hours.setScale(1, RoundingMode.HALF_UP);
        if (value.signum() < 0 || value.compareTo(MAX_HOURS) > 0) {
            throw ApiException.validation("hours", "Часы должны быть от 0 до 24");
        }
        return value;
    }

    private UUID validateTask(UUID organizationId, UUID taskId) {
        if (taskId == null) {
            return null;
        }
        projectsFacade
                .findTask(organizationId, taskId)
                .orElseThrow(() -> ApiException.validation("taskId", "Задача не найдена"));
        return taskId;
    }

    private void assertUnique(UUID organizationId, UUID employeeId, LocalDate date, UUID taskId) {
        boolean exists = taskId == null
                ? repository.existsByOrganizationIdAndEmployeeIdAndDateAndTaskIdIsNull(organizationId, employeeId, date)
                : repository.existsByOrganizationIdAndEmployeeIdAndDateAndTaskId(
                        organizationId, employeeId, date, taskId);
        if (exists) {
            throw ApiException.validation("date", "За эти сутки по этой задаче часы уже внесены");
        }
    }

    private TimeEntrySource resolveSource(TimeEntrySource source, UUID taskId) {
        if (source != null) {
            return source;
        }
        return taskId == null ? TimeEntrySource.MANUAL : TimeEntrySource.TASK;
    }

    private void publish(TimeEntry entry) {
        events.publishEvent(
                new Events.TimeEntryChanged(entry.getOrganizationId(), Set.of(entry.getEmployeeId())));
    }

    private LocalDate today(UUID organizationId) {
        return LocalDate.now(ZoneId.of(orgFacade.organization(organizationId).timezone()));
    }
}
