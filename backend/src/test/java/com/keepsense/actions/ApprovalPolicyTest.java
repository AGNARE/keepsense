package com.keepsense.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.keepsense.actions.domain.ActionType;
import com.keepsense.actions.domain.ApprovalKind;
import com.keepsense.actions.domain.ApprovalPolicy;
import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Политика согласования BR-ACT-1…6 (ТЗ 5.8) — каждая ветка без Spring и БД. */
class ApprovalPolicyTest {

    private static final BigDecimal HR_LIMIT = new BigDecimal("20000");

    private final ApprovalPolicy policy = ApprovalPolicy.INSTANCE;

    private ApprovalPolicy.Route route(
            ActionType type, String amount, Role authorRole, boolean otherHr, boolean otherOwner) {
        return policy.route(new ApprovalPolicy.Context(
                type,
                amount == null ? null : new BigDecimal(amount),
                authorRole,
                otherHr,
                otherOwner,
                HR_LIMIT));
    }

    @Test
    @DisplayName("BR-ACT-2: мера без денег от руководителя уходит HR")
    void managerMeasureRequiresHr_BR_ACT_2() {
        ApprovalPolicy.Route route = route(ActionType.RETENTION_MEASURE, null, Role.MANAGER, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.HR);
        assertThat(route.rule()).isEqualTo("BR-ACT-2");
        assertThat(route.requiredRole()).isEqualTo(Role.HR);
    }

    @Test
    @DisplayName("BR-ACT-2: мера без денег от HR утверждается автоматически")
    void hrMeasureAutoApproved_BR_ACT_2() {
        ApprovalPolicy.Route route = route(ActionType.RETENTION_MEASURE, null, Role.HR, false, false);
        assertThat(route.kind()).isEqualTo(ApprovalKind.AUTO_APPROVED);
        assertThat(route.autoApproved()).isTrue();
        assertThat(route.requiredRole()).isNull();
    }

    @Test
    @DisplayName("BR-ACT-2: мера без денег от владельца утверждается автоматически")
    void ownerMeasureAutoApproved_BR_ACT_2() {
        assertThat(route(ActionType.RETENTION_MEASURE, null, Role.OWNER, false, false).kind())
                .isEqualTo(ApprovalKind.AUTO_APPROVED);
    }

    @Test
    @DisplayName("BR-ACT-3: премия руководителя до лимита — HR")
    void bonusByManagerWithinLimitGoesToHr_BR_ACT_3() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "20000.00", Role.MANAGER, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.HR);
        assertThat(route.requiredRole()).isEqualTo(Role.HR);
    }

    @Test
    @DisplayName("BR-ACT-3: премия руководителя выше лимита — владелец")
    void bonusByManagerAboveLimitGoesToOwner_BR_ACT_3() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "20000.01", Role.MANAGER, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.OWNER);
        assertThat(route.rule()).isEqualTo("BR-ACT-3");
        assertThat(route.requiredRole()).isEqualTo(Role.OWNER);
    }

    @Test
    @DisplayName("BR-ACT-3: премию HR до лимита утверждает другой HR")
    void bonusByHrWithOtherHrGoesToHr_BR_ACT_3() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "5000.00", Role.HR, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.HR);
        assertThat(route.rule()).isEqualTo("BR-ACT-3");
    }

    @Test
    @DisplayName("BR-ACT-5: единственный HR не утверждает свою премию даже до лимита — эскалация владельцу")
    void singleHrBonusGoesToOwner_BR_ACT_5() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "5000.00", Role.HR, false, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.OWNER);
        assertThat(route.rule()).isEqualTo("BR-ACT-5");
    }

    @Test
    @DisplayName("BR-ACT-3: премия HR выше лимита — владелец независимо от числа HR")
    void bonusByHrAboveLimitGoesToOwner_BR_ACT_3() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "30000.00", Role.HR, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.OWNER);
        assertThat(route.rule()).isEqualTo("BR-ACT-3");
    }

    @Test
    @DisplayName("BR-ACT-6: премию владельца до лимита утверждает HR")
    void bonusByOwnerWithinLimitGoesToHr_BR_ACT_6() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "10000.00", Role.OWNER, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.HR);
        assertThat(route.rule()).isEqualTo("BR-ACT-6");
    }

    @Test
    @DisplayName("BR-ACT-6: премию владельца выше лимита утверждает второй владелец")
    void bonusByOwnerAboveLimitGoesToSecondOwner_BR_ACT_6() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "30000.00", Role.OWNER, true, true);
        assertThat(route.kind()).isEqualTo(ApprovalKind.OWNER);
        assertThat(route.requiredRole()).isEqualTo(Role.OWNER);
    }

    @Test
    @DisplayName("BR-ACT-6: единственный владелец утверждает свою премию сам (с комментарием)")
    void singleOwnerSelfApproves_BR_ACT_6() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "10000.00", Role.OWNER, false, false);
        assertThat(route.kind()).isEqualTo(ApprovalKind.SELF_APPROVED);
        assertThat(route.selfApproved()).isTrue();
        assertThat(route.requiredRole()).isEqualTo(Role.OWNER);
    }

    @Test
    @DisplayName("BR-ACT-6: единственный владелец без HR и с суммой выше лимита — тоже самоутверждение")
    void singleOwnerAboveLimitSelfApproves_BR_ACT_6() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "99999.00", Role.OWNER, false, false);
        assertThat(route.kind()).isEqualTo(ApprovalKind.SELF_APPROVED);
    }

    @Test
    @DisplayName("BR-ACT-1: автор не может утверждать своё предложение")
    void authorCannotDecideOwn_BR_ACT_1() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "5000.00", Role.MANAGER, true, true);
        assertThat(policy.canDecide(route, Role.HR, false)).isTrue();
        assertThat(policy.canDecide(route, Role.HR, true)).isFalse();
        assertThat(policy.canDecide(route, Role.MANAGER, false)).isFalse();
        assertThat(policy.canDecide(route, Role.OWNER, false)).isFalse();
    }

    @Test
    @DisplayName("BR-ACT-6: самоутверждение доступно только автору-владельцу")
    void selfApprovalOnlyForAuthorOwner_BR_ACT_6() {
        ApprovalPolicy.Route route = route(ActionType.BONUS, "10000.00", Role.OWNER, false, false);
        assertThat(policy.canDecide(route, Role.OWNER, true)).isTrue();
        assertThat(policy.canDecide(route, Role.OWNER, false)).isFalse();
        assertThat(policy.canDecide(route, Role.HR, true)).isFalse();
    }

    @Test
    @DisplayName("Автоутверждённое действие не требует решения")
    void autoApprovedHasNoDecider_BR_ACT_2() {
        ApprovalPolicy.Route route = route(ActionType.RETENTION_MEASURE, null, Role.HR, true, true);
        assertThat(policy.canDecide(route, Role.HR, false)).isFalse();
        assertThat(policy.canDecide(route, Role.OWNER, false)).isFalse();
    }

    @Test
    @DisplayName("Сотрудник не предлагает действия — политика это отвергает")
    void employeeCannotPropose() {
        assertThatThrownBy(() -> route(ActionType.BONUS, "1000.00", Role.EMPLOYEE, true, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Сумма без значения считается «до лимита» (премия без суммы невозможна, но политика устойчива)")
    void nullAmountTreatedAsWithinLimit() {
        assertThat(route(ActionType.BONUS, null, Role.MANAGER, true, true).kind())
                .isEqualTo(ApprovalKind.HR);
    }
}