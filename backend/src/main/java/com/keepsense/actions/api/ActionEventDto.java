package com.keepsense.actions.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** Событие журнала действия (FR-ACT-12). */
public record ActionEventDto(
        UUID id,
        String type,
        String typeTitle,
        UUID actorId,
        String actorName,
        String fromStatus,
        String toStatus,
        JsonNode payload,
        Instant at) {}