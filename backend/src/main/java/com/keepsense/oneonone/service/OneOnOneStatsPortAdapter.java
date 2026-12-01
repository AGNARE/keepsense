package com.keepsense.oneonone.service;

import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.signals.service.port.OneOnOneStatsPort;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Реализация {@link OneOnOneStatsPort} (ТЗ 5.1 п. 6, FR-1ON1-6): считает {@code COMPLETED} и {@code MISSED} за
 * интервал. {@code CANCELLED} не учитывается — встречу отменили, а не пропустили.
 *
 * <p>Бин заменяет заглушку из {@code SignalPortsConfig} (D-207).
 */
@Component
@Transactional(readOnly = true)
public class OneOnOneStatsPortAdapter implements OneOnOneStatsPort {

    private final OneOnOneRepository meetings;
    private final OrgFacade orgFacade;

    public OneOnOneStatsPortAdapter(OneOnOneRepository meetings, OrgFacade orgFacade) {
        this.meetings = meetings;
        this.orgFacade = orgFacade;
    }

    @Override
    public Stats stats(UUID organizationId, UUID employeeId, LocalDate from, LocalDate to) {
        if (organizationId == null || employeeId == null || from == null || to == null) {
            return new Stats(0, 0);
        }
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<OneOnOne> found =
                meetings.findByOrganizationIdAndEmployeeIdAndStatusInAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(
                        organizationId,
                        employeeId,
                        List.of(OneOnOneStatus.COMPLETED, OneOnOneStatus.MISSED),
                        start,
                        end);
        int completed = 0;
        int missed = 0;
        for (OneOnOne meeting : found) {
            if (meeting.getStatus() == OneOnOneStatus.COMPLETED) {
                completed++;
            } else if (meeting.getStatus() == OneOnOneStatus.MISSED) {
                missed++;
            }
        }
        return new Stats(completed, missed);
    }
}
