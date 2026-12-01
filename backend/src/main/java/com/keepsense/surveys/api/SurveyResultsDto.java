package com.keepsense.surveys.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /surveys/results} (FR-SRV-6): агрегаты по организации/подразделению/команде, динамика по раундам
 * и доля ответивших. Группы меньше порога в {@code groups} не попадают — они перечислены в {@code hidden}
 * с пояснением; руководителю при маленькой команде возвращается 403 с тем же пояснением.
 */
public record SurveyResultsDto(
        UUID roundId,
        Instant opensAt,
        String groupBy,
        int minGroupSize,
        List<GroupDto> groups,
        List<HiddenGroupDto> hidden) {

    public record GroupDto(
            String id,
            String name,
            int respondents,
            int invited,
            double responseRate,
            Double averageIndex,
            List<QuestionAverageDto> questions,
            List<RoundPointDto> dynamics) {}

    public record QuestionAverageDto(String questionId, String text, Double average) {}

    public record RoundPointDto(UUID roundId, Instant opensAt, Double averageIndex) {}

    public record HiddenGroupDto(String name, String reason) {}
}
