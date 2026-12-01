package com.keepsense.shared.event;

import java.util.Set;
import java.util.UUID;

/**
 * Доменные события (раздел 6.4 ТЗ). Публикуются после коммита через {@code @TransactionalEventListener(AFTER_COMMIT)}.
 * Все события несут организацию и список затронутых сотрудников — этого достаточно триггеру пересчёта.
 */
public final class Events {

    private Events() {}

    public record EmployeeChanged(UUID organizationId, Set<UUID> employeeIds) {}

    /**
     * Создано приглашение (FR-NTF-2, D-102: {@code INVITATION_CREATED}).
     *
     * <p>Событие, а не прямой вызов: {@code identity} не должен зависеть от {@code notifications}
     * (иначе получился бы цикл модулей), а уведомление отправляет подписчик.
     */
    public record UserInvited(UUID organizationId, UUID userId, UUID employeeId, String activationPath) {}

    public record TaskChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record TimeEntryChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record AbsenceChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record ManagerRatingChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record SurveyAnswered(UUID organizationId, Set<UUID> employeeIds) {}

    public record OneOnOneChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record ImportCompleted(UUID organizationId, Set<UUID> employeeIds) {}

    public record ActionStatusChanged(UUID organizationId, Set<UUID> employeeIds) {}

    public record SettingsChanged(UUID organizationId) {}

    public record RiskRecalculated(UUID organizationId, Set<UUID> employeeIds) {}
}
