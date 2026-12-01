package com.keepsense.oneonone.api;

import java.time.Instant;
import java.util.UUID;

/** Назначение встречи (FR-1ON1-1): сотрудник, время и необязательная тема. */
public record CreateOneOnOneRequest(UUID employeeId, Instant scheduledAt, String topic) {}
