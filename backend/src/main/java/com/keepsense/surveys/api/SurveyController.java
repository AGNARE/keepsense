package com.keepsense.surveys.api;

import com.keepsense.surveys.service.SurveyService;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Пульс-опрос (раздел 8.4 ТЗ). Логика — в {@link SurveyService}. */
@RestController
@RequestMapping("/api/v1/surveys")
public class SurveyController {

    private final SurveyService surveyService;

    public SurveyController(SurveyService surveyService) {
        this.surveyService = surveyService;
    }

    @GetMapping("/current")
    @PreAuthorize("hasAuthority('survey.take')")
    public SurveyCurrentDto current() {
        return surveyService.current();
    }

    @PostMapping("/{roundId}/answers")
    @PreAuthorize("hasAuthority('survey.take')")
    public SurveyAnswerResultDto answer(
            @PathVariable UUID roundId, @RequestBody SurveyAnswersRequest request) {
        return surveyService.submit(roundId, request);
    }

    @GetMapping("/results")
    @PreAuthorize("hasAuthority('survey.results.read')")
    public SurveyResultsDto results(
            @RequestParam(name = "roundId", required = false) UUID roundId,
            @RequestParam(name = "groupBy", required = false, defaultValue = "org") String groupBy) {
        return surveyService.results(roundId, groupBy);
    }

    @GetMapping("/template")
    @PreAuthorize("hasAuthority('survey.manage')")
    public SurveyTemplateDto template() {
        return surveyService.template();
    }

    @PutMapping("/template")
    @PreAuthorize("hasAuthority('survey.manage')")
    public SurveyTemplateDto updateTemplate(@RequestBody SurveyTemplateRequest request) {
        return surveyService.updateTemplate(request);
    }

    @GetMapping("/schedule")
    @PreAuthorize("hasAuthority('survey.manage')")
    public SurveyScheduleDto schedule() {
        return surveyService.schedule();
    }

    @PutMapping("/schedule")
    @PreAuthorize("hasAuthority('survey.manage')")
    public SurveyScheduleDto updateSchedule(@RequestBody SurveyScheduleRequest request) {
        return surveyService.updateSchedule(request);
    }
}
