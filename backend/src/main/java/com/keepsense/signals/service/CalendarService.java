package com.keepsense.signals.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.signals.api.HolidayDto;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Рабочий календарь (FR-SIG-5): праздники организации. Рабочие дни и норма часов — в {@link WorkingCalendar}. */
@Service
@Transactional(readOnly = true)
public class CalendarService {

    private final OrgFacade orgFacade;

    public CalendarService(OrgFacade orgFacade) {
        this.orgFacade = orgFacade;
    }

    public List<HolidayDto> holidays(UUID organizationId, Integer year) {
        return orgFacade.holidayList(organizationId, year).stream()
                .map(holiday -> new HolidayDto(holiday.id(), holiday.date(), holiday.name()))
                .toList();
    }

    @Transactional
    public HolidayDto add(UUID organizationId, LocalDate date, String name) {
        OrgFacade.HolidayInfo holiday = orgFacade.addHoliday(organizationId, date, name);
        return new HolidayDto(holiday.id(), holiday.date(), holiday.name());
    }

    @Transactional
    public void remove(UUID organizationId, UUID holidayId) {
        orgFacade.removeHoliday(organizationId, holidayId);
    }
}
