package com.keepsense.signals.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.signals.service.formula.WorkloadFormula;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Рабочий календарь организации (FR-SIG-5): рабочие дни из {@code organization.work_days_mask}
 * (бит 0 — понедельник), норма часов в день и праздники из {@code holiday}.
 */
@Service
@Transactional(readOnly = true)
public class WorkingCalendar {

    private final OrgFacade orgFacade;

    public WorkingCalendar(OrgFacade orgFacade) {
        this.orgFacade = orgFacade;
    }

    public BigDecimal hoursPerDay(UUID organizationId) {
        return orgFacade.organization(organizationId).workHoursPerDay();
    }

    public short workDaysMask(UUID organizationId) {
        return orgFacade.organization(organizationId).workDaysMask();
    }

    public boolean isWorkingDay(UUID organizationId, LocalDate date) {
        short mask = workDaysMask(organizationId);
        int bit = 1 << (date.getDayOfWeek().getValue() - 1);
        if ((mask & bit) == 0) {
            return false;
        }
        return !orgFacade.holidays(organizationId, date, date).contains(date);
    }

    /** Рабочие дни интервала включительно, без праздников. */
    public List<LocalDate> workingDays(UUID organizationId, LocalDate from, LocalDate to) {
        short mask = workDaysMask(organizationId);
        Set<LocalDate> holidays = orgFacade.holidays(organizationId, from, to);
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            int bit = 1 << (date.getDayOfWeek().getValue() - 1);
            if ((mask & bit) != 0 && !holidays.contains(date)) {
                days.add(date);
            }
        }
        return days;
    }

    /** Ёмкость интервала с учётом отсутствий (5.2, FR-SIG-3). */
    public BigDecimal capacity(UUID organizationId, LocalDate from, LocalDate to, Set<LocalDate> absenceDays) {
        return WorkloadFormula.capacity(workingDays(organizationId, from, to), hoursPerDay(organizationId), absenceDays);
    }
}
