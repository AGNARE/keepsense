package com.keepsense.actions.domain;

/** Кто утверждает действие по политике 5.8. */
public enum ApprovalKind {
    /** Мера без денег от HR/владельца: сразу APPROVED, в журнале auto_approved (BR-ACT-2). */
    AUTO_APPROVED,
    /** Утверждает HR (BR-ACT-2, BR-ACT-3, BR-ACT-5, BR-ACT-6). */
    HR,
    /** Утверждает владелец: сумма выше лимита HR или единственный HR — автор (BR-ACT-3, BR-ACT-5, BR-ACT-6). */
    OWNER,
    /** Единственный владелец утверждает своё предложение с обязательным комментарием (BR-ACT-6). */
    SELF_APPROVED
}