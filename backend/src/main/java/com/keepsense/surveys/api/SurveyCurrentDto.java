package com.keepsense.surveys.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /surveys/current} (FR-SRV-4): открытый раунд пользователя, вопросы, текст об использовании данных
 * и признак «уже ответил». {@code round == null} — открытого раунда нет.
 */
public record SurveyCurrentDto(RoundDto round, boolean answered, boolean draft, List<AnswerDto> answers) {

    public record RoundDto(
            UUID id,
            Instant opensAt,
            Instant closesAt,
            int templateVersion,
            String noticeText,
            List<QuestionDto> questions) {}

    public record QuestionDto(String id, String text) {}

    public record AnswerDto(String questionId, Integer value) {}
}
