package com.keepsense.shared.ports;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Порт рекомендаций для модуля {@code risk} (радар показывает сегмент): реализуется модулем {@code reco}.
 * Интерфейс в {@code shared}, чтобы не возникало циклической зависимости {@code risk ↔ reco}.
 */
public interface RecommendationPort {

    record Summary(String segment, String text, java.util.List<String> suggestedActions, Double kpi) {}

    Map<UUID, Summary> currentFor(UUID organizationId, Collection<UUID> employeeIds);
}
