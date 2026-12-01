package com.keepsense.surveys.api;

import java.util.List;

/** Текущий шаблон (для экрана настроек): версия, текст-уведомление и вопросы. */
public record SurveyTemplateDto(int version, String noticeText, List<SurveyCurrentDto.QuestionDto> questions) {}
