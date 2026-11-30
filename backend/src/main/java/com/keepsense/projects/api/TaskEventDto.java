package com.keepsense.projects.api;

import java.time.Instant;
import java.util.UUID;

/** Событие истории задачи (FR-PRJ-2, FR-PRJ-3). */
public record TaskEventDto(
        UUID id, String type, String fromValue, String toValue, UUID actorId, String actorName, Instant at) {}
