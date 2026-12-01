package com.keepsense.surveys.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.security.Role;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.surveys.api.SurveyAnswerResultDto;
import com.keepsense.surveys.api.SurveyAnswersRequest;
import com.keepsense.surveys.api.SurveyCurrentDto;
import com.keepsense.surveys.api.SurveyResultsDto;
import com.keepsense.surveys.api.SurveyScheduleDto;
import com.keepsense.surveys.api.SurveyScheduleRequest;
import com.keepsense.surveys.api.SurveyTemplateDto;
import com.keepsense.surveys.api.SurveyTemplateRequest;
import com.keepsense.surveys.domain.PulseFrequency;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.domain.PulseSchedule;
import com.keepsense.surveys.domain.PulseTemplate;
import com.keepsense.surveys.domain.PulseResponse;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.repo.PulseResponseRepository;
import com.keepsense.surveys.repo.PulseTemplateRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Пульс-опрос (ТЗ 4.4, 8.4): прохождение, ответы, агрегаты, шаблон и расписание.
 *
 * <p>Правила: один ответ на раунд (повтор — 409 {@code ALREADY_ANSWERED}), после отправки изменить нельзя, черновик
 * можно править; агрегаты руководителя скрываются при размере группы меньше порога (FR-SRV-6).
 */
@Service
@Transactional
public class SurveyService {

    private static final int DYNAMICS_ROUNDS = 6;

    private final PulseRoundRepository rounds;
    private final PulseTemplateRepository templates;
    private final PulseResponseRepository responses;
    private final SurveyTemplateService templateService;
    private final SurveyScheduleService scheduleService;
    private final OrgFacade orgFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final SettingsFacade settingsFacade;
    private final ApplicationEventPublisher publisher;
    private final ObjectMapper objectMapper;

    public SurveyService(
            PulseRoundRepository rounds,
            PulseTemplateRepository templates,
            PulseResponseRepository responses,
            SurveyTemplateService templateService,
            SurveyScheduleService scheduleService,
            OrgFacade orgFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            SettingsFacade settingsFacade,
            ApplicationEventPublisher publisher,
            ObjectMapper objectMapper) {
        this.rounds = rounds;
        this.templates = templates;
        this.responses = responses;
        this.templateService = templateService;
        this.scheduleService = scheduleService;
        this.orgFacade = orgFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.settingsFacade = settingsFacade;
        this.publisher = publisher;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ прохождение

    @Transactional(readOnly = true)
    public SurveyCurrentDto current() {
        AuthPrincipal principal = currentUserProvider.require();
        PulseRound round = rounds
                .findFirstByOrganizationIdAndOpensAtLessThanEqualAndClosesAtGreaterThanEqualOrderByOpensAtDesc(
                        principal.organizationId(), Instant.now(), Instant.now())
                .orElse(null);
        if (round == null) {
            return new SurveyCurrentDto(null, false, false, List.of());
        }
        PulseTemplate template = templates
                .findById(round.getTemplateId())
                .orElseThrow(() -> ApiException.notFound("Шаблон опроса не найден"));
        List<SurveyQuestion> questions = templateService.questions(template);
        PulseResponse response = principal.employeeId() == null
                ? null
                : responses
                        .findByRoundIdAndEmployeeId(round.getId(), principal.employeeId())
                        .orElse(null);
        boolean answered = response != null && !response.isDraft();
        boolean draft = response != null && response.isDraft();
        List<SurveyCurrentDto.AnswerDto> answers =
                response == null ? List.of() : toAnswerList(response.getAnswers());
        SurveyCurrentDto.RoundDto roundDto = new SurveyCurrentDto.RoundDto(
                round.getId(),
                round.getOpensAt(),
                round.getClosesAt(),
                template.getVersion(),
                template.getNoticeText(),
                questions.stream()
                        .map(question -> new SurveyCurrentDto.QuestionDto(question.id(), question.text()))
                        .toList());
        return new SurveyCurrentDto(roundDto, answered, draft, answers);
    }

    public SurveyAnswerResultDto submit(UUID roundId, SurveyAnswersRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        if (principal.employeeId() == null) {
            throw ApiException.accessDenied("Учётная запись не связана с сотрудником: ответить на опрос нельзя");
        }
        PulseRound round = rounds
                .findByIdAndOrganizationId(roundId, principal.organizationId())
                .orElseThrow(() -> ApiException.notFound("Раунд опроса не найден"));
        if (!round.isOpen(Instant.now())) {
            throw new ApiException(ApiErrorCode.INVALID_TRANSITION, "Раунд закрыт: ответить уже нельзя");
        }
        PulseTemplate template = templates
                .findById(round.getTemplateId())
                .orElseThrow(() -> ApiException.notFound("Шаблон опроса не найден"));
        List<SurveyQuestion> questions = templateService.questions(template);
        Map<String, Integer> answers = validateAnswers(questions, request);

        PulseResponse response = responses
                .findByRoundIdAndEmployeeId(roundId, principal.employeeId())
                .orElse(null);
        if (response != null && !response.isDraft()) {
            throw new ApiException(
                    ApiErrorCode.ALREADY_ANSWERED,
                    "Ответ на этот раунд уже отправлен. Изменить его нельзя (FR-SRV-3)");
        }
        if (response == null) {
            response = new PulseResponse();
            response.setOrganizationId(principal.organizationId());
            response.setRoundId(roundId);
            response.setEmployeeId(principal.employeeId());
        }
        boolean draft = request.isDraft();
        response.setAnswers(toJson(answers));
        response.setDraft(draft);
        response.setSubmittedAt(Instant.now());
        responses.save(response);

        if (!draft) {
            publisher.publishEvent(
                    new Events.SurveyAnswered(principal.organizationId(), Set.of(principal.employeeId())));
        }
        return new SurveyAnswerResultDto(!draft, draft, response.getSubmittedAt());
    }

    private Map<String, Integer> validateAnswers(List<SurveyQuestion> questions, SurveyAnswersRequest request) {
        if (request == null || request.answers() == null || request.answers().isEmpty()) {
            throw ApiException.validation("answers", "Нужен хотя бы один ответ");
        }
        Map<String, Integer> byId = new LinkedHashMap<>();
        for (SurveyQuestion question : questions) {
            byId.put(question.id(), null);
        }
        Map<String, Integer> result = new LinkedHashMap<>();
        for (SurveyAnswersRequest.AnswerItem item : request.answers()) {
            if (item == null || item.questionId() == null) {
                throw ApiException.validation("answers", "У ответа не указан вопрос");
            }
            if (!byId.containsKey(item.questionId())) {
                throw ApiException.validation("answers", "Вопрос " + item.questionId() + " не входит в шаблон раунда");
            }
            if (item.value() == null || item.value() < 1 || item.value() > 5) {
                throw ApiException.validation("answers", "Оценка должна быть от 1 до 5");
            }
            if (result.put(item.questionId(), item.value()) != null) {
                throw ApiException.validation("answers", "Ответ на вопрос " + item.questionId() + " передан дважды");
            }
        }
        if (!request.isDraft() && result.size() < questions.size()) {
            throw ApiException.validation("answers", "Отправка требует ответов на все вопросы шаблона");
        }
        return result;
    }

    // ------------------------------------------------------------------ агрегаты

    @Transactional(readOnly = true)
    public SurveyResultsDto results(UUID roundId, String groupBy) {
        AuthPrincipal principal = currentUserProvider.require();
        UUID organizationId = principal.organizationId();
        String mode = groupBy == null || groupBy.isBlank() ? "org" : groupBy;
        if (!List.of("org", "department", "team").contains(mode)) {
            throw ApiException.validation("groupBy", "Допустимые значения: org, department, team");
        }
        PulseRound round = roundId == null ? latestRound(organizationId) : rounds
                .findByIdAndOrganizationId(roundId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Раунд опроса не найден"));
        int minGroupSize = settingsFacade.surveys(organizationId).minGroupSize();
        boolean teamScope = accessPolicy.scopeOf(Permission.SURVEY_RESULTS_READ) == Role.Scope.TEAM;
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.SURVEY_RESULTS_READ);

        List<OrgFacade.EmployeeInfo> employees = orgFacade.activeEmployees(organizationId);
        Map<UUID, OrgFacade.EmployeeInfo> employeesById = new LinkedHashMap<>();
        for (OrgFacade.EmployeeInfo employee : employees) {
            employeesById.put(employee.id(), employee);
        }
        Map<UUID, Map<String, Integer>> answersByEmployee = answersByEmployee(round.getId());

        Map<String, GroupSpec> groups = teamScope
                ? teamScopeGroups(visible)
                : groupsForMode(mode, organizationId, employees, employeesById);

        List<SurveyResultsDto.GroupDto> visibleGroups = new ArrayList<>();
        List<SurveyResultsDto.HiddenGroupDto> hidden = new ArrayList<>();
        for (GroupSpec group : groups.values()) {
            List<UUID> members = group.members().stream().filter(employeesById::containsKey).toList();
            List<Map<String, Integer>> groupAnswers = members.stream()
                    .map(answersByEmployee::get)
                    .filter(java.util.Objects::nonNull)
                    .toList();
            int respondents = groupAnswers.size();
            if (!SurveyAggregator.visible(respondents, minGroupSize)) {
                String reason = "Ответивших " + respondents + " — меньше порога " + minGroupSize
                        + ", агрегат не показывается";
                if (teamScope) {
                    throw ApiException.accessDenied("Агрегат команды скрыт: " + reason);
                }
                hidden.add(new SurveyResultsDto.HiddenGroupDto(group.name(), reason));
                continue;
            }
            int invited = teamScope || !"org".equals(mode) ? members.size() : round.getInvitedCount();
            List<SurveyResultsDto.QuestionAverageDto> questionAverages = new ArrayList<>();
            for (SurveyQuestion question : templateService.questions(
                    templates.findById(round.getTemplateId()).orElseThrow())) {
                questionAverages.add(new SurveyResultsDto.QuestionAverageDto(
                        question.id(),
                        question.text(),
                        SurveyAggregator.averageQuestion(groupAnswers, question.id())));
            }
            visibleGroups.add(new SurveyResultsDto.GroupDto(
                    group.id(),
                    group.name(),
                    respondents,
                    invited,
                    SurveyAggregator.responseRate(respondents, invited),
                    SurveyAggregator.averageIndex(groupAnswers),
                    questionAverages,
                    dynamics(organizationId, round, members)));
        }
        return new SurveyResultsDto(
                round.getId(), round.getOpensAt(), mode, minGroupSize, visibleGroups, hidden);
    }

    private PulseRound latestRound(UUID organizationId) {
        return rounds
                .findByOrganizationIdAndOpensAtLessThanEqualOrderByOpensAtDesc(
                        organizationId, Instant.now(), PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Раундов опроса ещё не было"));
    }

    private Map<UUID, Map<String, Integer>> answersByEmployee(UUID roundId) {
        Map<UUID, Map<String, Integer>> result = new LinkedHashMap<>();
        for (PulseResponse response : responses.findByRoundIdAndDraftFalse(roundId)) {
            result.put(response.getEmployeeId(), toAnswerMap(response.getAnswers()));
        }
        return result;
    }

    private Map<String, GroupSpec> teamScopeGroups(Set<UUID> visible) {
        Map<String, GroupSpec> groups = new LinkedHashMap<>();
        groups.put("team", new GroupSpec(null, "Моя команда", new ArrayList<>(visible)));
        return groups;
    }

    private Map<String, GroupSpec> groupsForMode(
            String mode,
            UUID organizationId,
            List<OrgFacade.EmployeeInfo> employees,
            Map<UUID, OrgFacade.EmployeeInfo> employeesById) {
        Map<String, GroupSpec> groups = new LinkedHashMap<>();
        if ("org".equals(mode)) {
            groups.put(
                    "org",
                    new GroupSpec(
                            null,
                            orgFacade.organization(organizationId).name(),
                            employees.stream().map(OrgFacade.EmployeeInfo::id).toList()));
            return groups;
        }
        if ("department".equals(mode)) {
            Map<UUID, String> departmentNames = new LinkedHashMap<>();
            for (OrgFacade.DepartmentInfo department : orgFacade.departments(organizationId)) {
                departmentNames.put(department.id(), department.name());
            }
            for (OrgFacade.EmployeeInfo employee : employees) {
                String key = employee.departmentId() == null ? "none" : employee.departmentId().toString();
                String name = employee.departmentId() == null
                        ? "Без подразделения"
                        : departmentNames.getOrDefault(employee.departmentId(), "Подразделение");
                groups.computeIfAbsent(key, ignored -> new GroupSpec(key, name, new ArrayList<>()))
                        .members()
                        .add(employee.id());
            }
            return groups;
        }
        for (OrgFacade.EmployeeInfo employee : employees) {
            String key = employee.managerId() == null ? "none" : employee.managerId().toString();
            String name = employee.managerId() == null
                    ? "Без руководителя"
                    : employeesById
                            .getOrDefault(employee.managerId(), employee)
                            .fullName();
            groups.computeIfAbsent(key, ignored -> new GroupSpec(key, name, new ArrayList<>()))
                    .members()
                    .add(employee.id());
        }
        return groups;
    }

    private List<SurveyResultsDto.RoundPointDto> dynamics(UUID organizationId, PulseRound current, List<UUID> members) {
        List<SurveyResultsDto.RoundPointDto> points = new ArrayList<>();
        if (members.isEmpty()) {
            return points;
        }
        List<PulseRound> history = rounds.findByOrganizationIdAndOpensAtLessThanEqualOrderByOpensAtDesc(
                organizationId, current.getOpensAt(), PageRequest.of(0, DYNAMICS_ROUNDS));
        for (PulseRound round : history) {
            List<Map<String, Integer>> answers = responses
                    .findByRoundIdAndDraftFalseAndEmployeeIdIn(round.getId(), members)
                    .stream()
                    .map(response -> toAnswerMap(response.getAnswers()))
                    .toList();
            points.add(new SurveyResultsDto.RoundPointDto(
                    round.getId(), round.getOpensAt(), SurveyAggregator.averageIndex(answers)));
        }
        return points;
    }

    // ------------------------------------------------------------------ настройка

    @Transactional(readOnly = true)
    public SurveyTemplateDto template() {
        AuthPrincipal principal = currentUserProvider.require();
        PulseTemplate template = templateService.activeTemplate(principal.organizationId());
        return new SurveyTemplateDto(
                template.getVersion(),
                template.getNoticeText(),
                templateService.questions(template).stream()
                        .map(question -> new SurveyCurrentDto.QuestionDto(question.id(), question.text()))
                        .toList());
    }

    public SurveyTemplateDto updateTemplate(SurveyTemplateRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        List<SurveyQuestion> questions = request == null || request.questions() == null
                ? List.of()
                : request.questions().stream()
                        .map(item -> new SurveyQuestion(item.id(), item.text()))
                        .toList();
        PulseTemplate saved = templateService.update(
                principal.organizationId(), questions, request == null ? null : request.noticeText(), principal.userId());
        return new SurveyTemplateDto(
                saved.getVersion(),
                saved.getNoticeText(),
                templateService.questions(saved).stream()
                        .map(question -> new SurveyCurrentDto.QuestionDto(question.id(), question.text()))
                        .toList());
    }

    @Transactional(readOnly = true)
    public SurveyScheduleDto schedule() {
        AuthPrincipal principal = currentUserProvider.require();
        PulseSchedule schedule = scheduleService.schedule(principal.organizationId());
        return new SurveyScheduleDto(
                schedule.getFrequency().name(), schedule.getWeekday(), schedule.getWindowDays(), schedule.isEnabled());
    }

    public SurveyScheduleDto updateSchedule(SurveyScheduleRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        PulseFrequency frequency = null;
        if (request != null && request.frequency() != null && !request.frequency().isBlank()) {
            try {
                frequency = PulseFrequency.valueOf(request.frequency().trim().toUpperCase());
            } catch (IllegalArgumentException error) {
                throw ApiException.validation("frequency", "Допустимые значения: WEEKLY, BIWEEKLY, MONTHLY");
            }
        }
        PulseSchedule saved = scheduleService.update(
                principal.organizationId(),
                frequency,
                request == null ? null : request.weekday(),
                request == null ? null : request.windowDays(),
                request == null ? null : request.enabled(),
                principal.userId());
        return new SurveyScheduleDto(
                saved.getFrequency().name(), saved.getWeekday(), saved.getWindowDays(), saved.isEnabled());
    }

    // ------------------------------------------------------------------ вспомогательное

    private ObjectNode toJson(Map<String, Integer> answers) {
        ObjectNode node = objectMapper.createObjectNode();
        answers.forEach(node::put);
        return node;
    }

    private Map<String, Integer> toAnswerMap(JsonNode node) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (node == null || !node.isObject()) {
            return result;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            if (field.getValue() != null && field.getValue().isNumber()) {
                result.put(field.getKey(), field.getValue().asInt());
            }
        }
        return result;
    }

    private List<SurveyCurrentDto.AnswerDto> toAnswerList(JsonNode node) {
        List<SurveyCurrentDto.AnswerDto> result = new ArrayList<>();
        toAnswerMap(node).forEach((questionId, value) -> result.add(new SurveyCurrentDto.AnswerDto(questionId, value)));
        return result;
    }

    /** Группа агрегата: идентификатор (для ссылок), имя и сотрудники. */
    private record GroupSpec(String id, String name, List<UUID> members) {}
}
