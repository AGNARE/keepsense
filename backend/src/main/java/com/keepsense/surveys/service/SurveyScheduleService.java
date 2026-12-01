package com.keepsense.surveys.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.surveys.domain.PulseFrequency;
import com.keepsense.surveys.domain.PulseSchedule;
import com.keepsense.surveys.repo.PulseScheduleRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Расписание пульса (FR-SRV-2): одна запись на организацию, по умолчанию выключено. */
@Service
@Transactional
public class SurveyScheduleService {

    private final PulseScheduleRepository schedules;
    private final AuditFacade auditFacade;

    public SurveyScheduleService(PulseScheduleRepository schedules, AuditFacade auditFacade) {
        this.schedules = schedules;
        this.auditFacade = auditFacade;
    }

    public PulseSchedule schedule(UUID organizationId) {
        return schedules
                .findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    PulseSchedule created = new PulseSchedule();
                    created.setOrganizationId(organizationId);
                    created.setFrequency(PulseFrequency.WEEKLY);
                    created.setWeekday((short) 1);
                    created.setWindowDays((short) 2);
                    created.setEnabled(false);
                    return schedules.save(created);
                });
    }

    public PulseSchedule update(
            UUID organizationId,
            PulseFrequency frequency,
            Integer weekday,
            Integer windowDays,
            Boolean enabled,
            UUID actorUserId) {
        PulseSchedule schedule = schedule(organizationId);
        if (frequency != null) {
            schedule.setFrequency(frequency);
        }
        if (weekday != null) {
            if (weekday < 1 || weekday > 7) {
                throw ApiException.validation("weekday", "День недели: от 1 (понедельник) до 7 (воскресенье)");
            }
            schedule.setWeekday(weekday.shortValue());
        }
        if (windowDays != null) {
            if (windowDays < 1 || windowDays > 14) {
                throw ApiException.validation("windowDays", "Окно ответа: от 1 до 14 дней");
            }
            schedule.setWindowDays(windowDays.shortValue());
        }
        if (enabled != null) {
            schedule.setEnabled(enabled);
        }
        PulseSchedule saved = schedules.save(schedule);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("frequency", saved.getFrequency().name());
        details.put("weekday", saved.getWeekday());
        details.put("windowDays", saved.getWindowDays());
        details.put("enabled", saved.isEnabled());
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.SETTINGS_CHANGED, "survey_schedule", organizationId.toString(), details);
        return saved;
    }
}
