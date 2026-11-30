package com.keepsense.actions.domain;

import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Политика согласования действий (ТЗ 5.8, BR-ACT-1…6). Чистая функция без Spring и БД — ядро продукта,
 * поэтому покрыта unit-тестами по каждой ветке.
 *
 * <p>Правила:
 * <ul>
 *   <li>BR-ACT-1 — автор не утверждает своё предложение;</li>
 *   <li>BR-ACT-2 — мера без денег: от руководителя утверждает HR, от HR/владельца — автоутверждение;</li>
 *   <li>BR-ACT-3 — премия до {@code hr_approval_limit} — HR, выше — владелец;</li>
 *   <li>BR-ACT-5 — если автор HR и других активных HR нет, утверждает владелец;</li>
 *   <li>BR-ACT-6 — премию владельца утверждает HR (до лимита) или второй владелец; единственный владелец
 *       может самоутвердить с обязательным комментарием ({@link ApprovalKind#SELF_APPROVED}).</li>
 * </ul>
 */
public final class ApprovalPolicy {

    /** Контекст решения об утверждающем. Всё, что нужно, передаётся снаружи — политика не ходит в БД. */
    public record Context(
            ActionType type,
            BigDecimal amount,
            Role authorRole,
            boolean otherActiveHrExists,
            boolean otherActiveOwnerExists,
            BigDecimal hrApprovalLimit) {

        public Context {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(authorRole, "authorRole");
        }
    }

    /** Маршрут согласования: кто утверждает и какое правило сработало. */
    public record Route(ApprovalKind kind, String rule) {

        public boolean autoApproved() {
            return kind == ApprovalKind.AUTO_APPROVED;
        }

        public boolean selfApproved() {
            return kind == ApprovalKind.SELF_APPROVED;
        }

        /** Роль, которая должна утвердить действие; {@code null} для автоутверждения. */
        public Role requiredRole() {
            return switch (kind) {
                case HR -> Role.HR;
                case OWNER, SELF_APPROVED -> Role.OWNER;
                case AUTO_APPROVED -> null;
            };
        }
    }

    public static final ApprovalPolicy INSTANCE = new ApprovalPolicy();

    public Route route(Context context) {
        if (context.authorRole() != Role.MANAGER && context.authorRole() != Role.HR && context.authorRole() != Role.OWNER) {
            throw new IllegalArgumentException("Роль не может предлагать действия: " + context.authorRole());
        }
        if (context.type() == ActionType.RETENTION_MEASURE) {
            return context.authorRole() == Role.MANAGER
                    ? new Route(ApprovalKind.HR, "BR-ACT-2")
                    : new Route(ApprovalKind.AUTO_APPROVED, "BR-ACT-2");
        }
        BigDecimal limit = context.hrApprovalLimit() == null ? BigDecimal.ZERO : context.hrApprovalLimit();
        boolean withinLimit = context.amount() == null || context.amount().compareTo(limit) <= 0;
        return switch (context.authorRole()) {
            // BR-ACT-4: руководитель выбирает уровень, сумму считает сервер; утверждает HR или владелец
            case MANAGER -> withinLimit
                    ? new Route(ApprovalKind.HR, "BR-ACT-3")
                    : new Route(ApprovalKind.OWNER, "BR-ACT-3");
            // BR-ACT-5: единственный HR не может утвердить свою премию — эскалация владельцу
            case HR -> withinLimit && context.otherActiveHrExists()
                    ? new Route(ApprovalKind.HR, "BR-ACT-3")
                    : new Route(ApprovalKind.OWNER, withinLimit ? "BR-ACT-5" : "BR-ACT-3");
            case OWNER -> {
                if (withinLimit && context.otherActiveHrExists()) {
                    yield new Route(ApprovalKind.HR, "BR-ACT-6");
                }
                if (context.otherActiveOwnerExists()) {
                    yield new Route(ApprovalKind.OWNER, "BR-ACT-6");
                }
                // BR-ACT-6: единственный владелец — самоутверждение с обязательным комментарием
                yield new Route(ApprovalKind.SELF_APPROVED, "BR-ACT-6");
            }
            default -> throw new IllegalStateException("Неподдерживаемая роль: " + context.authorRole());
        };
    }

    /**
     * Может ли пользователь с этой ролью принять решение по маршруту.
     *
     * @param actorIsAuthor автор предложения — тот же пользователь
     */
    public boolean canDecide(Route route, Role actorRole, boolean actorIsAuthor) {
        if (route == null || route.kind() == null) {
            return false;
        }
        if (route.kind() == ApprovalKind.AUTO_APPROVED) {
            // Автоутверждение уже состоялось при создании: решать нечего.
            return false;
        }
        if (route.kind() == ApprovalKind.SELF_APPROVED) {
            // BR-ACT-6: единственный владелец утверждает своё, но только с комментарием (проверяет сервис).
            return actorRole == Role.OWNER && actorIsAuthor;
        }
        if (actorIsAuthor) {
            return false; // BR-ACT-1
        }
        return switch (route.kind()) {
            case HR -> actorRole == Role.HR;
            case OWNER -> actorRole == Role.OWNER;
            default -> false;
        };
    }
}