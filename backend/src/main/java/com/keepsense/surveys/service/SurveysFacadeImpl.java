package com.keepsense.surveys.service;

import com.keepsense.surveys.SurveysFacade;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.domain.PulseResponse;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.repo.PulseResponseRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link SurveysFacade} для «Моей очереди» и метрик. */
@Service
@Transactional(readOnly = true)
public class SurveysFacadeImpl implements SurveysFacade {

    private final PulseRoundRepository rounds;
    private final PulseResponseRepository responses;

    public SurveysFacadeImpl(PulseRoundRepository rounds, PulseResponseRepository responses) {
        this.rounds = rounds;
        this.responses = responses;
    }

    @Override
    public Optional<RoundInfo> openRound(UUID organizationId) {
        Instant now = Instant.now();
        return rounds
                .findFirstByOrganizationIdAndOpensAtLessThanEqualAndClosesAtGreaterThanEqualOrderByOpensAtDesc(
                        organizationId, now, now)
                .map(this::toInfo);
    }

    @Override
    public List<RoundInfo> recentRounds(UUID organizationId, int limit) {
        int size = limit <= 0 ? 6 : Math.min(limit, 24);
        List<RoundInfo> result = new ArrayList<>();
        for (PulseRound round : rounds.findByOrganizationIdAndOpensAtLessThanEqualOrderByOpensAtDesc(
                organizationId, Instant.now(), PageRequest.of(0, size))) {
            result.add(toInfo(round));
        }
        return result;
    }

    @Override
    public boolean answered(UUID organizationId, UUID roundId, UUID employeeId) {
        if (roundId == null || employeeId == null) {
            return false;
        }
        return responses.findByRoundIdAndEmployeeId(roundId, employeeId).map(r -> !r.isDraft()).orElse(false);
    }

    private RoundInfo toInfo(PulseRound round) {
        List<PulseResponse> submitted = responses.findByRoundIdAndDraftFalse(round.getId());
        List<java.util.Map<String, Integer>> answers = new ArrayList<>();
        for (PulseResponse response : submitted) {
            java.util.Map<String, Integer> map = new java.util.LinkedHashMap<>();
            if (response.getAnswers() != null && response.getAnswers().isObject()) {
                response.getAnswers()
                        .fields()
                        .forEachRemaining(field -> {
                            if (field.getValue() != null && field.getValue().isNumber()) {
                                map.put(field.getKey(), field.getValue().asInt());
                            }
                        });
            }
            answers.add(map);
        }
        return new RoundInfo(
                round.getId(),
                round.getOpensAt(),
                round.getClosesAt(),
                round.getInvitedCount(),
                submitted.size(),
                SurveyAggregator.averageIndex(answers));
    }
}
