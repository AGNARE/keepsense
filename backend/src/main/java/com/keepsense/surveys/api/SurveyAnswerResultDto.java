package com.keepsense.surveys.api;

import java.time.Instant;

/** Результат отправки ответа: {@code answered = true} только для отправленного (не черновика) ответа. */
public record SurveyAnswerResultDto(boolean answered, boolean draft, Instant submittedAt) {}
