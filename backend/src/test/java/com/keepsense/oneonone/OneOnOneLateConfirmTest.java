package com.keepsense.oneonone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.oneonone.service.OneOnOneService;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * FR-1ON1-3: снятие отметки MISSED в течение 14 дней ставит COMPLETED и {@code late_confirmed = true}.
 * Позже 14 дней — просто COMPLETED без {@code late_confirmed}.
 */
class OneOnOneLateConfirmTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID ORGANIZER = UUID.randomUUID();
    private static final UUID ORGANIZER_USER = UUID.randomUUID();
    private static final UUID HR_USER = UUID.randomUUID();
    private static final UUID HR_EMPLOYEE = UUID.randomUUID();

    private final OneOnOneRepository meetings = mock(OneOnOneRepository.class);
    private final OrgFacade orgFacade = mock(OrgFacade.class);
    private final IdentityFacade identityFacade = mock(IdentityFacade.class);
    private final AccessPolicy accessPolicy = mock(AccessPolicy.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
    private final NotificationFacade notifications = mock(NotificationFacade.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

    @BeforeEach
    void setUp() {
        when(accessPolicy.has(any())).thenReturn(true);
        when(accessPolicy.canAccessEmployee(any(), any())).thenReturn(true);
        when(meetings.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(orgFacade.employeesByIds(any(), any())).thenReturn(List.of(
                employee(EMPLOYEE, "Сотрудник Тестовый"), employee(ORGANIZER, "Руководитель Тестовый")));
        when(identityFacade.userByEmployee(ORG, ORGANIZER))
                .thenReturn(Optional.of(new IdentityFacade.UserInfo(
                        ORGANIZER_USER, ORGANIZER, "manager@test", Role.MANAGER, UserStatus.ACTIVE)));
        asUser(ORGANIZER_USER, ORGANIZER, Role.MANAGER);
    }

    private void asUser(UUID userId, UUID employeeId, Role role) {
        when(currentUserProvider.require())
                .thenReturn(new AuthPrincipal(userId, employeeId, ORG, "user@test", "Пользователь", role));
    }

    private OneOnOneService service() {
        return new OneOnOneService(
                meetings, orgFacade, identityFacade, accessPolicy, currentUserProvider, notifications, publisher);
    }

    private OrgFacade.EmployeeInfo employee(UUID id, String name) {
        return new OrgFacade.EmployeeInfo(
                id,
                ORG,
                name,
                name.toLowerCase().replace(' ', '.') + "@test",
                null,
                "Инженер",
                Grade.MIDDLE,
                null,
                LocalDate.now().minusMonths(12),
                new BigDecimal("60000.00"),
                EmployeeStatus.ACTIVE,
                null);
    }

    private OneOnOne meeting(OneOnOneStatus status, Instant scheduledAt) {
        OneOnOne meeting = new OneOnOne();
        meeting.setOrganizationId(ORG);
        meeting.setEmployeeId(EMPLOYEE);
        meeting.setOrganizerId(ORGANIZER);
        meeting.setScheduledAt(scheduledAt);
        meeting.setStatus(status);
        return meeting;
    }

    @Test
    @DisplayName("MISSED, отмечено «состоялась» через 10 дней → COMPLETED + late_confirmed (FR-1ON1-3)")
    void lateConfirmedWithinFourteenDays_FR_1ON1_3() {
        OneOnOne meeting = meeting(OneOnOneStatus.MISSED, Instant.now().minus(Duration.ofDays(10)));
        when(meetings.findByIdAndOrganizationId(meeting.getId(), ORG)).thenReturn(Optional.of(meeting));

        var dto = service().complete(meeting.getId(), null);

        assertThat(meeting.getStatus()).isEqualTo(OneOnOneStatus.COMPLETED);
        assertThat(meeting.isLateConfirmed()).isTrue();
        assertThat(dto.lateConfirmed()).isTrue();
    }

    @Test
    @DisplayName("MISSED, отмечено «состоялась» через 20 дней → COMPLETED без late_confirmed (FR-1ON1-3)")
    void notLateConfirmedAfterFourteenDays_FR_1ON1_3() {
        OneOnOne meeting = meeting(OneOnOneStatus.MISSED, Instant.now().minus(Duration.ofDays(20)));
        when(meetings.findByIdAndOrganizationId(meeting.getId(), ORG)).thenReturn(Optional.of(meeting));

        service().complete(meeting.getId(), null);

        assertThat(meeting.getStatus()).isEqualTo(OneOnOneStatus.COMPLETED);
        assertThat(meeting.isLateConfirmed()).isFalse();
    }

    @Test
    @DisplayName("Плановая встреча не считается поздней (FR-1ON1-3)")
    void plannedIsNotLate() {
        OneOnOne meeting = meeting(OneOnOneStatus.PLANNED, Instant.now().minus(Duration.ofDays(2)));
        when(meetings.findByIdAndOrganizationId(meeting.getId(), ORG)).thenReturn(Optional.of(meeting));

        service().complete(meeting.getId(), null);

        assertThat(meeting.getStatus()).isEqualTo(OneOnOneStatus.COMPLETED);
        assertThat(meeting.isLateConfirmed()).isFalse();
    }

    @Test
    @DisplayName("Отменённую встречу нельзя отметить состоявшейся (FR-1ON1-2)")
    void cancelledCannotBeCompleted_FR_1ON1_2() {
        OneOnOne meeting = meeting(OneOnOneStatus.CANCELLED, Instant.now().minus(Duration.ofDays(1)));
        when(meetings.findByIdAndOrganizationId(meeting.getId(), ORG)).thenReturn(Optional.of(meeting));

        assertThatThrownBy(() -> service().complete(meeting.getId(), null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("запланированную или пропущенную");
    }

    @Test
    @DisplayName("Заметки пишет только автор встречи, HR получает 403 (FR-1ON1-4)")
    void onlyAuthorWritesNotes_FR_1ON1_4() {
        OneOnOne meeting = meeting(OneOnOneStatus.PLANNED, Instant.now().plus(Duration.ofDays(1)));
        when(meetings.findByIdAndOrganizationId(meeting.getId(), ORG)).thenReturn(Optional.of(meeting));
        asUser(HR_USER, HR_EMPLOYEE, Role.HR);

        assertThatThrownBy(() -> service().complete(meeting.getId(), "секретная заметка"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("только её автор");
        assertThat(meeting.getNotes()).isNull();
    }
}
