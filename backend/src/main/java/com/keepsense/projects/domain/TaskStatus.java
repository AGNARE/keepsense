package com.keepsense.projects.domain;

/** Статус задачи (FR-PRJ-2). Любой переход разрешён, каждый пишется в {@code task_event}. */
public enum TaskStatus {
    TODO,
    IN_PROGRESS,
    REVIEW,
    DONE
}
