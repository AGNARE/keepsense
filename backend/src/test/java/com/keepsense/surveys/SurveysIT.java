package com.keepsense.surveys;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.keepsense.org.OrgFacade;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.service.PulseScheduler;
import com.keepsense.support.AbstractIntegrationTest;
import com.keepsense.support.ApiClient;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * S7 — пульс-опрос через реальный HTTP (ТЗ 4.4, 8.4): прохождение в два клика, повтор 409, черновик,
 * скрытие агрегата у руководителя при маленькой группе.
 */
class SurveysIT extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Bishkek");

    @Autowired
    private PulseScheduler pulseScheduler;

    @Autowired
    private PulseRoundRepository rounds;

    @Autowired
    private OrgFacade orgFacade;

    @Test
    @DisplayName("S7: пульс проходится в два клика, повторная отправка — 409 (FR-SRV-3, FR-SRV-4)")
    void pulseIsTwoClicksAndRepeatIsConflict_FR_SRV_3() {
        ApiClient employee = employeeClient();
        UUID roundId = ensureOpenRound();

        var current = employee.get("/api/v1/surveys/current");
        assertThat(current.status()).isEqualTo(200);
        assertThat(current.json().path("round").path("id").asText()).isEqualTo(roundId.toString());
        assertThat(current.json().path("answered").asBoolean()).isFalse();
        assertThat(current.json().path("round").path("noticeText").asText()).isNotBlank();
        JsonNode questions = current.json().path("round").path("questions");
        assertThat(questions.size()).isBetween(3, 5);

        // клик 1 — открыть опрос, клик 2 — отправить ответы
        var submitted = employee.post("/api/v1/surveys/" + roundId + "/answers", answers(questions, 4));
        assertThat(submitted.status()).isEqualTo(200);
        assertThat(submitted.json().path("answered").asBoolean()).isTrue();
        assertThat(submitted.json().path("draft").asBoolean()).isFalse();

        var repeat = employee.post("/api/v1/surveys/" + roundId + "/answers", answers(questions, 5));
        assertThat(repeat.status()).isEqualTo(409);
        assertThat(repeat.json().path("code").asText()).isEqualTo("ALREADY_ANSWERED");

        var after = employee.get("/api/v1/surveys/current");
        assertThat(after.json().path("answered").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("Черновик сохраняется и правится, после отправки — нельзя (FR-SRV-3)")
    void draftCanBeEdited_FR_SRV_3() {
        ApiClient hr = hrClient();
        UUID roundId = ensureOpenRound();
        JsonNode questions = hr.get("/api/v1/surveys/current").json().path("round").path("questions");
        assertThat(questions.size()).isGreaterThanOrEqualTo(3);

        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("answers", List.of(Map.of(
                "questionId", questions.get(0).path("id").asText(), "value", 5)));
        draft.put("draft", true);
        var saved = hr.post("/api/v1/surveys/" + roundId + "/answers", draft);
        assertThat(saved.status()).isEqualTo(200);
        assertThat(saved.json().path("draft").asBoolean()).isTrue();
        assertThat(saved.json().path("answered").asBoolean()).isFalse();

        var current = hr.get("/api/v1/surveys/current");
        assertThat(current.json().path("draft").asBoolean()).isTrue();
        assertThat(current.json().path("answers").size()).isEqualTo(1);

        var submitted = hr.post("/api/v1/surveys/" + roundId + "/answers", answers(questions, 3));
        assertThat(submitted.status()).isEqualTo(200);
        assertThat(submitted.json().path("answered").asBoolean()).isTrue();

        var editAfterSubmit = hr.post("/api/v1/surveys/" + roundId + "/answers", answers(questions, 5));
        assertThat(editAfterSubmit.status()).isEqualTo(409);
    }

    @Test
    @DisplayName("Руководитель не видит агрегат, пока в группе меньше порога (FR-SRV-6)")
    void managerAggregateHiddenBelowThreshold_FR_SRV_6() {
        ensureOpenRound();

        var manager = managerClient().get("/api/v1/surveys/results?groupBy=org");
        assertThat(manager.status()).isEqualTo(403);
        assertThat(manager.json().path("detail").asText()).contains("порог");

        var hr = hrClient().get("/api/v1/surveys/results?groupBy=org");
        assertThat(hr.status()).isEqualTo(200);
        assertThat(hr.json().path("minGroupSize").asInt()).isEqualTo(5);
        int respondents = 0;
        for (JsonNode group : hr.json().path("groups")) {
            respondents += group.path("respondents").asInt();
        }
        if (respondents < 5) {
            assertThat(hr.json().path("groups").size()).isZero();
            assertThat(hr.json().path("hidden").size()).isGreaterThanOrEqualTo(1);
            assertThat(hr.json().path("hidden").get(0).path("reason").asText()).contains("порог");
        }
    }

    @Test
    @DisplayName("Шаблон и расписание меняет только survey.manage (FR-SRV-1, FR-SRV-2)")
    void templateAndScheduleRequireManage_FR_SRV_1() {
        ApiClient hr = hrClient();

        var forbidden = employeeClient().put("/api/v1/surveys/template", Map.of("questions", List.of()));
        assertThat(forbidden.status()).isEqualTo(403);

        List<Map<String, String>> questions = new ArrayList<>();
        questions.add(Map.of("id", "q1", "text", "Мне комфортна моя рабочая нагрузка"));
        questions.add(Map.of("id", "q2", "text", "Я понимаю, зачем нужна моя работа"));
        questions.add(Map.of("id", "q3", "text", "Я вижу для себя перспективу в компании"));
        var updated = hr.put("/api/v1/surveys/template", Map.of("questions", questions));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.json().path("version").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(updated.json().path("questions").size()).isEqualTo(3);

        var tooFew = hr.put("/api/v1/surveys/template", Map.of("questions", questions.subList(0, 2)));
        assertThat(tooFew.status()).isEqualTo(400);

        var schedule = hr.put(
                "/api/v1/surveys/schedule",
                Map.of("frequency", "BIWEEKLY", "weekday", 2, "windowDays", 3, "enabled", true));
        assertThat(schedule.status()).isEqualTo(200);
        assertThat(schedule.json().path("frequency").asText()).isEqualTo("BIWEEKLY");
        assertThat(schedule.json().path("weekday").asInt()).isEqualTo(2);

        var wrongFrequency = hr.put("/api/v1/surveys/schedule", Map.of("frequency", "DAILY"));
        assertThat(wrongFrequency.status()).isEqualTo(400);

        var read = hr.get("/api/v1/surveys/schedule");
        assertThat(read.status()).isEqualTo(200);
        assertThat(read.json().path("frequency").asText()).isEqualTo("BIWEEKLY");
    }

    // ------------------------------------------------------------------ помощники

    /** Включает расписание на сегодняшний день, создаёт раунд планировщиком и открывает его прямо сейчас. */
    private UUID ensureOpenRound() {
        ApiClient hr = hrClient();
        int weekday = LocalDate.now(ZONE).getDayOfWeek().getValue();
        var schedule = hr.put(
                "/api/v1/surveys/schedule",
                Map.of("frequency", "WEEKLY", "weekday", weekday, "windowDays", 2, "enabled", true));
        assertThat(schedule.status()).isEqualTo(200);

        pulseScheduler.run(Instant.now());

        UUID organizationId = orgFacade.findOrganization().orElseThrow().id();
        PulseRound round = rounds
                .findFirstByOrganizationIdOrderByOpensAtDesc(organizationId)
                .orElseThrow(() -> new AssertionError("Раунд пульса не создан"));
        round.setOpensAt(Instant.now().minusSeconds(3600));
        round.setClosesAt(Instant.now().plusSeconds(86_400));
        rounds.save(round);
        return round.getId();
    }

    private Map<String, Object> answers(JsonNode questions, int value) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (JsonNode question : questions) {
            items.add(Map.of("questionId", question.path("id").asText(), "value", value));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answers", items);
        body.put("draft", false);
        return body;
    }
}
