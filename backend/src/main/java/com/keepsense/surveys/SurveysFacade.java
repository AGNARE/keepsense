package com.keepsense.surveys;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code surveys} (правило 2 раздела 6.3): нужен «Моей очереди» и метрикам, чтобы не
 * ходить в чужие репозитории.
 */
public interface SurveysFacade {

    /** Сводка раунда: приглашённые, ответившие и средний индекс (FR-SRV-6). */
    record RoundInfo(
            UUID id, Instant opensAt, Instant closesAt, int invited, long responses, Double averageIndex) {}

    /** Открытый сейчас раунд. */
    Optional<RoundInfo> openRound(UUID organizationId);

    /** Последние раунды, новые сверху (не больше {@code limit}). */
    List<RoundInfo> recentRounds(UUID organizationId, int limit);

    /** Ответил ли сотрудник на раунд (отправленный ответ, не черновик). */
    boolean answered(UUID organizationId, UUID roundId, UUID employeeId);
}
