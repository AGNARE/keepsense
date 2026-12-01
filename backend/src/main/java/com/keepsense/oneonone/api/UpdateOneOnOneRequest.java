package com.keepsense.oneonone.api;

import java.time.Instant;

/** Правка встречи (FR-1ON1-2): тема, время и заметки. Заметки может менять только автор. */
public record UpdateOneOnOneRequest(String topic, Instant scheduledAt, String notes) {}
