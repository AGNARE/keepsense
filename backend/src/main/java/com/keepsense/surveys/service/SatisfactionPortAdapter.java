package com.keepsense.surveys.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.signals.service.port.SatisfactionPort;
import com.keepsense.surveys.domain.PulseResponse;
import com.keepsense.surveys.repo.PulseResponseRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Реализация {@link SatisfactionPort} (ТЗ 5.1 п. 5, 5.5, FR-SRV-7): средняя оценка пульса 1–5 по всем ответам
 * сотрудника за интервал. Нормировку {@code (avg − 1) / 4} делает {@code signals} — порт отдаёт сырое среднее.
 *
 * <p>Бин заменяет заглушку из {@code SignalPortsConfig} благодаря {@code @ConditionalOnMissingBean}.
 */
@Component
@Transactional(readOnly = true)
public class SatisfactionPortAdapter implements SatisfactionPort {

    private final PulseResponseRepository responses;
    private final OrgFacade orgFacade;

    public SatisfactionPortAdapter(PulseResponseRepository responses, OrgFacade orgFacade) {
        this.responses = responses;
        this.orgFacade = orgFacade;
    }

    @Override
    public OptionalDouble averageLikert(UUID organizationId, UUID employeeId, LocalDate from, LocalDate to) {
        if (organizationId == null || employeeId == null || from == null || to == null) {
            return OptionalDouble.empty();
        }
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        List<PulseResponse> answers = responses
                .findByOrganizationIdAndEmployeeIdAndDraftFalseAndSubmittedAtGreaterThanEqualAndSubmittedAtLessThan(
                        organizationId, employeeId, start, end);
        double sum = 0;
        int count = 0;
        for (PulseResponse response : answers) {
            if (response.getAnswers() == null || !response.getAnswers().isObject()) {
                continue;
            }
            Iterator<Map.Entry<String, com.fasterxml.jackson.databind.JsonNode>> fields =
                    response.getAnswers().fields();
            while (fields.hasNext()) {
                com.fasterxml.jackson.databind.JsonNode value = fields.next().getValue();
                if (value != null && value.isNumber()) {
                    sum += value.asDouble();
                    count++;
                }
            }
        }
        return count == 0 ? OptionalDouble.empty() : OptionalDouble.of(sum / count);
    }
}
