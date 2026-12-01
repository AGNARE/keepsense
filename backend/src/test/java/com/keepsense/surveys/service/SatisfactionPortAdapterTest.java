package com.keepsense.surveys.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.keepsense.org.OrgFacade;
import com.keepsense.surveys.domain.PulseResponse;
import com.keepsense.surveys.repo.PulseResponseRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Порт satisfaction (ТЗ 5.1 п. 5, 5.5, FR-SRV-7): отдаёт <b>сырое</b> среднее 1–5 по всем ответам за интервал.
 * Нормировку {@code (avg − 1) / 4} делает {@code signals} — здесь проверяется, что порт её не дублирует.
 */
class SatisfactionPortAdapterTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private final ObjectMapper mapper = new ObjectMapper();

    private PulseResponse response(int... values) {
        PulseResponse response = new PulseResponse();
        response.setOrganizationId(ORG);
        response.setEmployeeId(EMPLOYEE);
        ObjectNode node = mapper.createObjectNode();
        for (int index = 0; index < values.length; index++) {
            node.put("q" + (index + 1), values[index]);
        }
        response.setAnswers(node);
        response.setDraft(false);
        response.setSubmittedAt(Instant.now());
        return response;
    }

    private OrgFacade orgFacade() {
        OrgFacade orgFacade = mock(OrgFacade.class);
        when(orgFacade.organization(ORG))
                .thenReturn(new OrgFacade.OrgInfo(
                        ORG, "Демо", "KGS", "UTC", (short) 62, new BigDecimal("8.00"), Instant.now()));
        return orgFacade;
    }

    @SuppressWarnings("unchecked")
    private PulseResponseRepository repository(List<PulseResponse> answers) {
        PulseResponseRepository repository = mock(PulseResponseRepository.class);
        when(repository
                        .findByOrganizationIdAndEmployeeIdAndDraftFalseAndSubmittedAtGreaterThanEqualAndSubmittedAtLessThan(
                                any(), any(), any(), any()))
                .thenReturn(answers);
        return repository;
    }

    @Test
    @DisplayName("Среднее по всем ответам сотрудника за интервал, сырое 1–5 (FR-SRV-7)")
    void returnsRawMean_FR_SRV_7() {
        SatisfactionPortAdapter adapter =
                new SatisfactionPortAdapter(repository(List.of(response(4, 5), response(3))), orgFacade());

        OptionalDouble average = adapter.averageLikert(
                ORG, EMPLOYEE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31));

        assertThat(average).hasValue(4.0);
        // нормировка выполняется в signals: (avg − 1) / 4
        assertThat((average.getAsDouble() - 1.0) / 4.0).isEqualTo(0.75);
    }

    @Test
    @DisplayName("Нет ответов — пусто, и признак не считается «по факту» (ТЗ 5.1)")
    void emptyWhenNoAnswers() {
        SatisfactionPortAdapter adapter = new SatisfactionPortAdapter(repository(List.of()), orgFacade());

        assertThat(adapter.averageLikert(ORG, EMPLOYEE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
                .isEmpty();
    }

    @Test
    @DisplayName("Границы шкалы: все «1» → 1.0, все «5» → 5.0")
    void scaleBounds() {
        assertThat(new SatisfactionPortAdapter(repository(List.of(response(1, 1))), orgFacade())
                        .averageLikert(ORG, EMPLOYEE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
                .hasValue(1.0);
        assertThat(new SatisfactionPortAdapter(repository(List.of(response(5, 5))), orgFacade())
                        .averageLikert(ORG, EMPLOYEE, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)))
                .hasValue(5.0);
    }
}
