package com.keepsense.oneonone.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.security.Role;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Автопометка MISSED (FR-1ON1-3): 7 дней + оба напоминания; иначе встреча остаётся PLANNED. */
class OneOnOneMissedMarkerTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID ORGANIZER = UUID.randomUUID();
    private static final UUID ORGANIZER_USER = UUID.randomUUID();

    private final OneOnOneRepository meetings = mock(OneOnOneRepository.class);
    private final IdentityFacade identityFacade = mock(IdentityFacade.class);
    private final NotificationFacade notifications = mock(NotificationFacade.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final OrgFacade orgFacade = mock(OrgFacade.class);

    private OneOnOneMissedMarker marker() {
        when(orgFacade.findOrganization())
                .thenReturn(Optional.of(new OrgFacade.OrgInfo(
                        ORG, "Демо", "KGS", "UTC", (short) 62, new BigDecimal("8.00"), Instant.now())));
        when(identityFacade.userByEmployee(ORG, ORGANIZER))
                .thenReturn(Optional.of(new IdentityFacade.UserInfo(
                        ORGANIZER_USER, ORGANIZER, "manager@test", Role.MANAGER, UserStatus.ACTIVE)));
        return new OneOnOneMissedMarker(orgFacade, identityFacade, meetings, notifications, publisher);
    }

    private OneOnOne meeting(Instant scheduledAt, boolean dayReminder, boolean plus3Reminder) {
        OneOnOne meeting = new OneOnOne();
        meeting.setOrganizationId(ORG);
        meeting.setEmployeeId(EMPLOYEE);
        meeting.setOrganizerId(ORGANIZER);
        meeting.setScheduledAt(scheduledAt);
        meeting.setStatus(OneOnOneStatus.PLANNED);
        meeting.setReminderDaySentAt(dayReminder ? scheduledAt : null);
        meeting.setReminderPlus3SentAt(plus3Reminder ? scheduledAt.plus(Duration.ofDays(3)) : null);
        return meeting;
    }

    @Test
    @DisplayName("Через 7 дней после встречи ставится MISSED и уведомляется организатор (FR-1ON1-3)")
    void marksMissedAfterSevenDays_FR_1ON1_3() {
        Instant now = Instant.parse("2026-03-10T04:00:00Z");
        OneOnOne overdue = meeting(now.minus(Duration.ofDays(8)), true, true);
        when(meetings.findByOrganizationIdAndStatusAndScheduledAtBefore(
                        eq(ORG), eq(OneOnOneStatus.PLANNED), any()))
                .thenReturn(List.of(overdue));

        int marked = marker().run(now);

        assertThat(marked).isEqualTo(1);
        assertThat(overdue.getStatus()).isEqualTo(OneOnOneStatus.MISSED);
        verify(notifications)
                .send(eq(ORG), eq(ORGANIZER_USER), eq(NotificationType.ONE_ON_ONE_MISSED), any(), any(), any());
        verify(publisher).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("6 дней — ещё рано: встреча остаётся PLANNED (FR-1ON1-3)")
    void notMarkedBeforeSevenDays_FR_1ON1_3() {
        Instant now = Instant.parse("2026-03-10T04:00:00Z");
        OneOnOne recent = meeting(now.minus(Duration.ofDays(6)), true, true);
        when(meetings.findByOrganizationIdAndStatusAndScheduledAtBefore(
                        eq(ORG), eq(OneOnOneStatus.PLANNED), any()))
                .thenReturn(List.of(recent));

        assertThat(marker().run(now)).isZero();
        assertThat(recent.getStatus()).isEqualTo(OneOnOneStatus.PLANNED);
        verify(notifications, never()).send(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Без обоих напоминаний MISSED не ставится (FR-1ON1-3)")
    void requiresBothReminders_FR_1ON1_3() {
        Instant now = Instant.parse("2026-03-10T04:00:00Z");
        OneOnOne noPlus3 = meeting(now.minus(Duration.ofDays(9)), true, false);
        OneOnOne noDay = meeting(now.minus(Duration.ofDays(9)), false, true);
        when(meetings.findByOrganizationIdAndStatusAndScheduledAtBefore(
                        eq(ORG), eq(OneOnOneStatus.PLANNED), any()))
                .thenReturn(List.of(noPlus3, noDay));

        assertThat(marker().run(now)).isZero();
        assertThat(noPlus3.getStatus()).isEqualTo(OneOnOneStatus.PLANNED);
        assertThat(noDay.getStatus()).isEqualTo(OneOnOneStatus.PLANNED);
    }
}
