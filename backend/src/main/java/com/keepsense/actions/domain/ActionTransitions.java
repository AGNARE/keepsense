package com.keepsense.actions.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Допустимые переходы статусов (FR-ACT-3): {@code PROPOSED → APPROVED | REJECTED | CANCELLED};
 * {@code APPROVED → DONE | CANCELLED}. Всё остальное — 409 {@code INVALID_TRANSITION}.
 *
 * <p>Вынесено отдельным классом, чтобы матрицу переходов можно было проверить unit-тестом без БД и Spring.
 */
public final class ActionTransitions {

    private ActionTransitions() {}

    /** Куда можно перевести действие из текущего статуса. */
    public static Set<ActionStatus> allowed(ActionStatus from) {
        if (from == null) {
            return EnumSet.noneOf(ActionStatus.class);
        }
        return switch (from) {
            case PROPOSED -> EnumSet.of(ActionStatus.APPROVED, ActionStatus.REJECTED, ActionStatus.CANCELLED);
            case APPROVED -> EnumSet.of(ActionStatus.DONE, ActionStatus.CANCELLED);
            case REJECTED, CANCELLED, DONE -> EnumSet.noneOf(ActionStatus.class);
        };
    }

    public static boolean canTransition(ActionStatus from, ActionStatus to) {
        return to != null && allowed(from).contains(to);
    }

    /** Подсказка для текста ошибки: «из PROPOSED можно только в APPROVED, REJECTED, CANCELLED». */
    public static String describeAllowed(ActionStatus from) {
        Set<ActionStatus> allowed = allowed(from);
        return allowed.isEmpty() ? "переходов нет" : allowed.toString();
    }
}