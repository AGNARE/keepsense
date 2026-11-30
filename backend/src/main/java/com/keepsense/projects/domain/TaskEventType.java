package com.keepsense.projects.domain;

/** Типы событий истории задачи (раздел 7.2 ТЗ, {@code task_event.type}). */
public enum TaskEventType {
    CREATED,
    STATUS_CHANGED,
    REOPENED,
    ASSIGNEE_CHANGED,
    ESTIMATE_CHANGED,
    DUE_CHANGED,
    ARCHIVED,
    UPDATED
}
