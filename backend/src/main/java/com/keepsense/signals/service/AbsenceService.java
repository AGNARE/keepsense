package com.keepsense.signals.service;

import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import com.keepsense.signals.api.AbsenceDto;
import com.keepsense.signals.domain.Absence;
import com.keepsense.signals.domain.AbsenceType;
import com.keepsense.signals.repo.AbsenceRepository;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Отсутствия (FR-SIG-3): диапазон дат и тип, без причин. Отсутствия уменьшают ёмкость (5.2)
 * и исключают часы из переработок (5.4).
 */
@Service
@Transactional
public class AbsenceService {

    private final AbsenceRepository repository;
    private final AccessPolicy accessPolicy;
    private final SignalsMapper mapper;
    private final ApplicationEventPublisher events;

    public AbsenceService(
            AbsenceRepository repository,
            AccessPolicy accessPolicy,
            SignalsMapper mapper,
            ApplicationEventPublisher events) {
        this.repository = repository;
        this.accessPolicy = accessPolicy;
        this.mapper = mapper;
        this.events = events;
    }

    public record CreateCommand(UUID employeeId, LocalDate dateFrom, LocalDate dateTo, AbsenceType type) {}

    @Transactional(readOnly = true)
    public PageResponse<AbsenceDto> list(UUID employeeId, LocalDate from, LocalDate to, PageQuery pageQuery) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        Page<Absence> page;
        if (employeeId != null) {
            accessPolicy.assertCanAccessEmployee(employeeId, Permission.ABSENCE_WRITE);
            page = repository.searchByEmployee(user.organizationId(), employeeId, fromOrMin(from), toOrMax(to), pageQuery.toPageable());
        } else {
            Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.ABSENCE_WRITE);
            page = repository.searchByEmployees(user.organizationId(), visible, fromOrMin(from), toOrMax(to), pageQuery.toPageable());
        }
        List<AbsenceDto> items = mapper.toAbsenceDtos(user.organizationId(), page.getContent());
        return PageResponse.of(items, page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public AbsenceDto create(CreateCommand command) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        UUID employeeId = command.employeeId() == null ? user.employeeId() : command.employeeId();
        accessPolicy.assertCanAccessEmployee(employeeId, Permission.ABSENCE_WRITE);
        if (command.dateFrom() == null || command.dateTo() == null) {
            throw ApiException.validation("dateFrom", "Укажите период отсутствия");
        }
        if (command.dateTo().isBefore(command.dateFrom())) {
            throw ApiException.validation("dateTo", "Дата окончания раньше даты начала");
        }
        if (command.type() == null) {
            throw ApiException.validation("type", "Укажите тип отсутствия");
        }
        Absence absence = new Absence();
        absence.setOrganizationId(user.organizationId());
        absence.setEmployeeId(employeeId);
        absence.setDateFrom(command.dateFrom());
        absence.setDateTo(command.dateTo());
        absence.setType(command.type());
        Absence saved = repository.save(absence);
        events.publishEvent(new Events.AbsenceChanged(saved.getOrganizationId(), Set.of(employeeId)));
        return mapper.toAbsenceDto(user.organizationId(), saved);
    }

    public void delete(UUID id) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        Absence absence = repository
                .findByIdAndOrganizationId(id, user.organizationId())
                .orElseThrow(() -> ApiException.notFound("Отсутствие не найдено"));
        accessPolicy.assertCanAccessEmployee(absence.getEmployeeId(), Permission.ABSENCE_WRITE);
        repository.delete(absence);
        events.publishEvent(
                new Events.AbsenceChanged(absence.getOrganizationId(), Set.of(absence.getEmployeeId())));
    }

    /**
     * Дни отсутствия сотрудника внутри интервала — вход для расчёта ёмкости (5.2) и переработок (5.4).
     * Диапазоны обрезаются по границам интервала, чтобы не тянуть всю историю.
     */
    @Transactional(readOnly = true)
    public Set<LocalDate> absenceDays(UUID organizationId, UUID employeeId, LocalDate from, LocalDate to) {
        if (employeeId == null || from == null || to == null || to.isBefore(from)) {
            return Set.of();
        }
        Set<LocalDate> days = new HashSet<>();
        for (Absence absence : repository
                .findByOrganizationIdAndEmployeeIdAndDateFromLessThanEqualAndDateToGreaterThanEqual(
                        organizationId, employeeId, to, from)) {
            LocalDate start = absence.getDateFrom().isBefore(from) ? from : absence.getDateFrom();
            LocalDate end = absence.getDateTo().isAfter(to) ? to : absence.getDateTo();
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                days.add(date);
            }
        }
        return days;
    }

    /** Пустая граница периода означает «без ограничения»: подставляем типобезопасные крайние даты. */
    private static java.time.LocalDate fromOrMin(java.time.LocalDate value) {
        return value == null ? java.time.LocalDate.of(1900, 1, 1) : value;
    }

    private static java.time.LocalDate toOrMax(java.time.LocalDate value) {
        return value == null ? java.time.LocalDate.of(9999, 12, 31) : value;
    }

}
