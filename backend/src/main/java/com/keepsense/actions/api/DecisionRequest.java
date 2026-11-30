package com.keepsense.actions.api;

/** Комментарий решения: для отклонения обязателен, для утверждения — по желанию (FR-ACT-3). */
public record DecisionRequest(String comment) {}