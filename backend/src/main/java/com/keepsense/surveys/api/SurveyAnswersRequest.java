package com.keepsense.surveys.api;

import java.util.List;

/**
 * {@code POST /surveys/{roundId}/answers}: ответы Лайкерта 1–5. {@code draft = true} — сохранить черновик;
 * иначе — отправка, после которой изменить нельзя (FR-SRV-3).
 */
public record SurveyAnswersRequest(List<AnswerItem> answers, Boolean draft) {

    public record AnswerItem(String questionId, Integer value) {}

    public boolean isDraft() {
        return Boolean.TRUE.equals(draft);
    }
}
