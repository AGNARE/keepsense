package com.keepsense.surveys.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.surveys.domain.PulseTemplate;
import com.keepsense.surveys.repo.PulseTemplateRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Шаблон пульса (FR-SRV-1, FR-SRV-5): 3–5 вопросов Лайкерта 1–5, версионирование и текст о том, как используются
 * ответы. Активна ровно одна версия; правка создаёт новую версию и не ломает уже открытые раунды.
 */
@Service
@Transactional
public class SurveyTemplateService {

    private static final int MIN_QUESTIONS = 3;
    private static final int MAX_QUESTIONS = 5;
    private static final int MIN_TEXT = 5;
    private static final int MAX_TEXT = 300;

    /** Набор по умолчанию из FR-SRV-1; HR может отредактировать. */
    private static final List<SurveyQuestion> DEFAULT_QUESTIONS = List.of(
            new SurveyQuestion("q1", "Мне комфортна моя рабочая нагрузка"),
            new SurveyQuestion("q2", "Я понимаю, зачем нужна моя работа"),
            new SurveyQuestion("q3", "Я чувствую поддержку руководителя"),
            new SurveyQuestion("q4", "Я вижу для себя перспективу в компании"));

    private final PulseTemplateRepository templates;
    private final SettingsFacade settingsFacade;
    private final AuditFacade auditFacade;
    private final ObjectMapper objectMapper;

    public SurveyTemplateService(
            PulseTemplateRepository templates,
            SettingsFacade settingsFacade,
            AuditFacade auditFacade,
            ObjectMapper objectMapper) {
        this.templates = templates;
        this.settingsFacade = settingsFacade;
        this.auditFacade = auditFacade;
        this.objectMapper = objectMapper;
    }

    /** Активный шаблон; если его нет — создаётся версия 1 с набором по умолчанию. */
    public PulseTemplate activeTemplate(UUID organizationId) {
        return templates
                .findFirstByOrganizationIdAndActiveTrueOrderByVersionDesc(organizationId)
                .orElseGet(() -> createDefault(organizationId));
    }

    private PulseTemplate createDefault(UUID organizationId) {
        PulseTemplate template = new PulseTemplate();
        template.setOrganizationId(organizationId);
        template.setVersion(1);
        template.setQuestions(toJson(DEFAULT_QUESTIONS));
        template.setNoticeText(settingsFacade.dataUsageNotice(organizationId));
        template.setActive(true);
        return templates.save(template);
    }

    /**
     * Новая версия шаблона (FR-SRV-1). Предыдущая версия остаётся в истории для уже открытых раундов.
     */
    public PulseTemplate update(
            UUID organizationId,
            List<SurveyQuestion> questions,
            String noticeText,
            UUID actorUserId) {
        List<SurveyQuestion> normalized = normalize(questions);
        int version = templates
                .findFirstByOrganizationIdOrderByVersionDesc(organizationId)
                .map(current -> current.getVersion() + 1)
                .orElse(1);
        templates.deactivateAll(organizationId);

        PulseTemplate template = new PulseTemplate();
        template.setOrganizationId(organizationId);
        template.setVersion(version);
        template.setQuestions(toJson(normalized));
        template.setNoticeText(
                noticeText == null || noticeText.isBlank()
                        ? settingsFacade.dataUsageNotice(organizationId)
                        : noticeText.trim());
        template.setActive(true);
        PulseTemplate saved = templates.save(template);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("version", version);
        details.put("questions", normalized.size());
        auditFacade.record(
                organizationId, actorUserId, AuditEventType.SETTINGS_CHANGED, "survey_template", String.valueOf(version), details);
        return saved;
    }

    /** Проверка и нормализация вопросов: 3–5 штук, текст 5–300 символов, идентификаторы уникальны. */
    public List<SurveyQuestion> normalize(List<SurveyQuestion> questions) {
        if (questions == null || questions.size() < MIN_QUESTIONS || questions.size() > MAX_QUESTIONS) {
            throw ApiException.validation(
                    "questions", "В шаблоне должно быть от " + MIN_QUESTIONS + " до " + MAX_QUESTIONS + " вопросов");
        }
        List<SurveyQuestion> result = new ArrayList<>();
        Set<String> usedIds = new LinkedHashSet<>();
        int index = 1;
        for (SurveyQuestion question : questions) {
            String text = question == null || question.text() == null ? "" : question.text().trim();
            if (text.length() < MIN_TEXT || text.length() > MAX_TEXT) {
                throw ApiException.validation(
                        "questions", "Текст вопроса должен быть от " + MIN_TEXT + " до " + MAX_TEXT + " символов");
            }
            String id = question.id() == null || question.id().isBlank() ? "q" + index : question.id().trim();
            if (!id.matches("[A-Za-z0-9_-]{1,20}")) {
                throw ApiException.validation("questions", "Идентификатор вопроса: латиница, цифры, «-» и «_», до 20 символов");
            }
            if (!usedIds.add(id)) {
                throw ApiException.validation("questions", "Идентификаторы вопросов не должны повторяться");
            }
            result.add(new SurveyQuestion(id, text));
            index++;
        }
        return result;
    }

    public List<SurveyQuestion> questions(PulseTemplate template) {
        List<SurveyQuestion> result = new ArrayList<>();
        JsonNode node = template.getQuestions();
        if (node == null || !node.isArray()) {
            return result;
        }
        for (JsonNode item : node) {
            result.add(new SurveyQuestion(item.path("id").asText(), item.path("text").asText()));
        }
        return result;
    }

    private JsonNode toJson(List<SurveyQuestion> questions) {
        ArrayNode array = objectMapper.createArrayNode();
        for (SurveyQuestion question : questions) {
            ObjectNode node = array.addObject();
            node.put("id", question.id());
            node.put("text", question.text());
        }
        return array;
    }
}
