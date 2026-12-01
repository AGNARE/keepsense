package com.keepsense.surveys.api;

import java.util.List;

/** {@code PUT /surveys/template}: новая версия шаблона (3–5 вопросов). */
public record SurveyTemplateRequest(List<QuestionItem> questions, String noticeText) {

    public record QuestionItem(String id, String text) {}
}
