package com.keepsense.oneonone.domain;

/** Статус встречи 1:1 (FR-1ON1-2). {@code CANCELLED} не учитывается в признаке missed_1on1_ratio (FR-1ON1-6). */
public enum OneOnOneStatus {
    PLANNED,
    COMPLETED,
    CANCELLED,
    MISSED
}
