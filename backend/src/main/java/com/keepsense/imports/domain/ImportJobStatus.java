package com.keepsense.imports.domain;

/** Статусы задачи импорта (FR-IMP-5): {@code QUEUED → RUNNING → DONE | FAILED}. */
public enum ImportJobStatus {
    QUEUED,
    RUNNING,
    DONE,
    FAILED
}
