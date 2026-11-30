package com.keepsense.actions;

import static org.assertj.core.api.Assertions.assertThat;

import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.ActionTransitions;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Матрица переходов FR-ACT-3: допустимые и недопустимые переходы статусов действия. */
class TransitionTest {

    @Test
    @DisplayName("PROPOSED → APPROVED / REJECTED / CANCELLED")
    void proposedTransitions() {
        assertThat(ActionTransitions.allowed(ActionStatus.PROPOSED))
                .containsExactlyInAnyOrder(
                        ActionStatus.APPROVED, ActionStatus.REJECTED, ActionStatus.CANCELLED);
        assertThat(ActionTransitions.canTransition(ActionStatus.PROPOSED, ActionStatus.APPROVED)).isTrue();
        assertThat(ActionTransitions.canTransition(ActionStatus.PROPOSED, ActionStatus.DONE)).isFalse();
    }

    @Test
    @DisplayName("APPROVED → DONE / CANCELLED")
    void approvedTransitions() {
        assertThat(ActionTransitions.allowed(ActionStatus.APPROVED))
                .containsExactlyInAnyOrder(ActionStatus.DONE, ActionStatus.CANCELLED);
        assertThat(ActionTransitions.canTransition(ActionStatus.APPROVED, ActionStatus.REJECTED)).isFalse();
    }

    @Test
    @DisplayName("Закрытые статусы никуда не переводятся")
    void closedStatusesHaveNoTransitions() {
        for (ActionStatus status : Set.of(ActionStatus.REJECTED, ActionStatus.CANCELLED, ActionStatus.DONE)) {
            assertThat(ActionTransitions.allowed(status)).isEmpty();
            for (ActionStatus target : ActionStatus.values()) {
                assertThat(ActionTransitions.canTransition(status, target)).isFalse();
            }
        }
    }

    @Test
    @DisplayName("Полная матрица: ровно 5 допустимых переходов из 25")
    void fullMatrix() {
        int allowed = 0;
        for (ActionStatus from : ActionStatus.values()) {
            for (ActionStatus to : ActionStatus.values()) {
                if (ActionTransitions.canTransition(from, to)) {
                    allowed++;
                }
            }
        }
        assertThat(allowed).isEqualTo(5);
        assertThat(EnumSet.allOf(ActionStatus.class)).hasSize(5);
    }

    @Test
    @DisplayName("Переход в тот же статус запрещён")
    void sameStatusNotAllowed() {
        for (ActionStatus status : ActionStatus.values()) {
            assertThat(ActionTransitions.canTransition(status, status)).isFalse();
        }
    }

    @Test
    @DisplayName("null-статусы не ломают проверку")
    void nullSafe() {
        assertThat(ActionTransitions.canTransition(null, ActionStatus.APPROVED)).isFalse();
        assertThat(ActionTransitions.canTransition(ActionStatus.PROPOSED, null)).isFalse();
        assertThat(ActionTransitions.allowed(null)).isEmpty();
        assertThat(ActionTransitions.describeAllowed(ActionStatus.DONE)).isEqualTo("переходов нет");
    }
}