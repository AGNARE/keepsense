package com.keepsense.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.identity.IdentityFacade;
import com.keepsense.identity.domain.UserStatus;
import com.keepsense.notifications.domain.Notification;
import com.keepsense.notifications.repo.NotificationRepository;
import com.keepsense.notifications.service.InvitationNotifier;
import com.keepsense.notifications.service.MailGateway;
import com.keepsense.notifications.service.NotificationService;
import com.keepsense.notifications.service.RatingReminder;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.oneonone.service.OneOnOneReminder;
import com.keepsense.oneonone.service.OneOnOneService;
import com.keepsense.org.OrgFacade;
import com.keepsense.org.domain.EmployeeStatus;
import com.keepsense.org.domain.Grade;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Role;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.domain.PulseSchedule;
import com.keepsense.surveys.domain.PulseTemplate;
import com.keepsense.surveys.repo.PulseResponseRepository;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.repo.PulseScheduleRepository;
import com.keepsense.surveys.service.PulseReminder;
import com.keepsense.surveys.service.PulseRoundService;
import com.keepsense.surveys.service.SurveyQuestion;
import com.keepsense.surveys.service.SurveyTemplateService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * FR-NTF-2: каждый программный тип уведомления действительно отправляется. Здесь проверяются производители,
 * которых нельзя дёшево вызвать по HTTP (планировщики и подписчики); пользовательские сценарии покрыты
 * {@code NotificationsIT}, {@code SurveysIT} и {@code OneOnOneIT}.
 */
class NotificationDispatchTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID ORGANIZER_EMPLOYEE = UUID.randomUUID();
    private static final UUID ORGANIZER_USER = UUID.randomUUID();

    private final NotificationFacade notifications = mock(NotificationFacade.class);

    private OrgFacade.OrgInfo orgInfo() {
        return new OrgFacade.OrgInfo(
                ORG, "Демо", "KGS", "UTC", (short) 62, new BigDecimal("8.00"), Instant.parse("2026-01-01T00:00:00Z"));
    }

    private IdentityFacade.UserInfo user(UUID userId, UUID employeeId, Role role) {
        return new IdentityFacade.UserInfo(userId, employeeId, "user@test", role, UserStatus.ACTIVE);
    }

    private OrgFacade.EmployeeInfo employee(UUID id, String name, UUID managerId) {
        return new OrgFacade.EmployeeInfo(
                id,
                ORG,
                name,
                "e" + id.toString().substring(0, 6) + "@test",
                null,
                "Инженер",
                Grade.MIDDLE,
                managerId,
                LocalDate.now().minusMonths(12),
                new BigDecimal("60000.00"),
                EmployeeStatus.ACTIVE,
                null);
    }

    // ------------------------------------------------------------------ PULSE

    @Test
    @DisplayName("PULSE_ROUND_OPENED: планировщик уведомляет приглашённых (FR-SRV-2, FR-NTF-2)")
    void pulseRoundOpenedIsSent_FR_NTF_2() {
        PulseScheduleRepository schedules = mock(PulseScheduleRepository.class);
        PulseRoundRepository rounds = mock(PulseRoundRepository.class);
        SurveyTemplateService templates = mock(SurveyTemplateService.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        OrgFacade orgFacade = mock(OrgFacade.class);

        PulseSchedule schedule = new PulseSchedule();
        schedule.setOrganizationId(ORG);
        schedule.setEnabled(true);
        schedule.setWeekday((short) 1);
        schedule.setWindowDays((short) 2);
        when(schedules.findByOrganizationId(ORG)).thenReturn(Optional.of(schedule));

        PulseTemplate template = new PulseTemplate();
        template.setId(UUID.randomUUID());
        template.setOrganizationId(ORG);
        template.setVersion(1);
        template.setQuestions(new ObjectMapper().createArrayNode());
        when(templates.activeTemplate(ORG)).thenReturn(template);
        when(templates.questions(template)).thenReturn(List.of(new SurveyQuestion("q1", "Вопрос")));

        when(identityFacade.users(ORG)).thenReturn(List.of(user(USER, EMPLOYEE, Role.EMPLOYEE)));
        when(orgFacade.organization(ORG)).thenReturn(orgInfo());
        when(rounds.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        PulseRoundService service = new PulseRoundService(
                schedules, rounds, templates, identityFacade, orgFacade, notifications);
        // 2026-03-02 — понедельник
        Instant now = LocalDate.of(2026, 3, 2).atTime(10, 0).toInstant(ZoneOffset.UTC);

        assertThat(service.ensureRound(ORG, now)).isPresent();

        verify(notifications)
                .send(eq(ORG), eq(USER), eq(NotificationType.PULSE_ROUND_OPENED), any(), any(), any());
    }

    @Test
    @DisplayName("PULSE_REMINDER: не ответившим уходит напоминание (FR-SRV-2, FR-NTF-2)")
    void pulseReminderIsSent_FR_NTF_2() {
        PulseRoundService rounds = mock(PulseRoundService.class);
        PulseResponseRepository responses = mock(PulseResponseRepository.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        OrgFacade orgFacade = mock(OrgFacade.class);

        PulseRound round = new PulseRound();
        round.setOrganizationId(ORG);
        round.setTemplateId(UUID.randomUUID());
        round.setOpensAt(Instant.parse("2026-03-02T09:00:00Z"));
        round.setClosesAt(Instant.parse("2026-03-03T23:59:59Z"));
        Instant now = Instant.parse("2026-03-03T10:00:00Z");
        when(orgFacade.findOrganization()).thenReturn(Optional.of(orgInfo()));
        when(rounds.openRound(ORG, now)).thenReturn(Optional.of(round));
        when(identityFacade.users(ORG)).thenReturn(List.of(user(USER, EMPLOYEE, Role.EMPLOYEE)));
        when(responses.findByRoundIdAndEmployeeId(round.getId(), EMPLOYEE)).thenReturn(Optional.empty());

        PulseReminder reminder =
                new PulseReminder(orgFacade, identityFacade, rounds, responses, notifications);

        assertThat(reminder.run(now)).isEqualTo(1);
        verify(notifications)
                .send(eq(ORG), eq(USER), eq(NotificationType.PULSE_REMINDER), any(), any(), any());
    }

    // ------------------------------------------------------------------ ONE-ON-ONE

    @Test
    @DisplayName("ONE_ON_ONE_SCHEDULED: сотрудник узнаёт о встрече (FR-1ON1-1, FR-NTF-2)")
    void oneOnOneScheduledIsSent_FR_NTF_2() {
        OneOnOneRepository meetings = mock(OneOnOneRepository.class);
        OrgFacade orgFacade = mock(OrgFacade.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        AccessPolicy accessPolicy = mock(AccessPolicy.class);
        CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);

        when(currentUserProvider.require())
                .thenReturn(new AuthPrincipal(
                        ORGANIZER_USER, ORGANIZER_EMPLOYEE, ORG, "m@test", "Менеджер", Role.MANAGER));
        when(orgFacade.findEmployee(ORG, EMPLOYEE))
                .thenReturn(Optional.of(employee(EMPLOYEE, "Сотрудник", ORGANIZER_EMPLOYEE)));
        when(identityFacade.userByEmployee(ORG, EMPLOYEE))
                .thenReturn(Optional.of(user(USER, EMPLOYEE, Role.EMPLOYEE)));
        when(orgFacade.employeesByIds(any(), any()))
                .thenReturn(List.of(employee(EMPLOYEE, "Сотрудник", ORGANIZER_EMPLOYEE)));
        when(meetings.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        OneOnOneService service = new OneOnOneService(
                meetings, orgFacade, identityFacade, accessPolicy, currentUserProvider, notifications, publisher);
        service.create(new com.keepsense.oneonone.api.CreateOneOnOneRequest(
                EMPLOYEE, Instant.now().plusSeconds(86_400), "Разговор о перспективах"));

        verify(notifications)
                .send(eq(ORG), eq(USER), eq(NotificationType.ONE_ON_ONE_SCHEDULED), any(), any(), any());
    }

    @Test
    @DisplayName("ONE_ON_ONE_REMINDER: организатор получает напоминание в день встречи (FR-1ON1-3)")
    void oneOnOneReminderIsSent_FR_1ON1_3() {
        OneOnOneRepository meetings = mock(OneOnOneRepository.class);
        OrgFacade orgFacade = mock(OrgFacade.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);

        OneOnOne meeting = new OneOnOne();
        meeting.setOrganizationId(ORG);
        meeting.setEmployeeId(EMPLOYEE);
        meeting.setOrganizerId(ORGANIZER_EMPLOYEE);
        meeting.setScheduledAt(Instant.parse("2026-03-03T12:00:00Z"));
        meeting.setStatus(OneOnOneStatus.PLANNED);

        Instant now = Instant.parse("2026-03-03T09:00:00Z");
        when(orgFacade.findOrganization()).thenReturn(Optional.of(orgInfo()));
        when(meetings.findByOrganizationIdAndStatusAndScheduledAtBetween(
                        eq(ORG), eq(OneOnOneStatus.PLANNED), any(), any()))
                .thenReturn(List.of(meeting));
        when(identityFacade.userByEmployee(ORG, ORGANIZER_EMPLOYEE))
                .thenReturn(Optional.of(user(ORGANIZER_USER, ORGANIZER_EMPLOYEE, Role.MANAGER)));

        OneOnOneReminder reminder =
                new OneOnOneReminder(orgFacade, identityFacade, meetings, notifications);

        assertThat(reminder.run(now)).isEqualTo(1);
        assertThat(meeting.getReminderDaySentAt()).isEqualTo(now);
        verify(notifications)
                .send(eq(ORG), eq(ORGANIZER_USER), eq(NotificationType.ONE_ON_ONE_REMINDER), any(), any(), any());
    }

    // ------------------------------------------------------------------ RATING

    @Test
    @DisplayName("RATING_REQUIRED: руководителю с неоценённой командой (FR-NTF-2)")
    void ratingRequiredIsSent_FR_NTF_2() {
        OrgFacade orgFacade = mock(OrgFacade.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        SignalsFacade signalsFacade = mock(SignalsFacade.class);
        NotificationRepository repository = mock(NotificationRepository.class);

        UUID managerEmployee = UUID.randomUUID();
        UUID managerUser = UUID.randomUUID();
        UUID subordinate = UUID.randomUUID();
        when(orgFacade.findOrganization()).thenReturn(Optional.of(orgInfo()));
        when(orgFacade.activeEmployees(ORG)).thenReturn(List.of(employee(managerEmployee, "Руководитель", null)));
        when(orgFacade.hasSubordinates(ORG, managerEmployee)).thenReturn(true);
        when(signalsFacade.employeesNeedingRating(eq(ORG), eq(managerEmployee), any(YearMonth.class)))
                .thenReturn(List.of(subordinate));
        when(identityFacade.userByEmployee(ORG, managerEmployee))
                .thenReturn(Optional.of(user(managerUser, managerEmployee, Role.MANAGER)));
        when(repository.existsByOrganizationIdAndUserIdAndTypeAndCreatedAtAfter(any(), any(), any(), any()))
                .thenReturn(false);

        RatingReminder reminder = new RatingReminder(
                orgFacade, identityFacade, signalsFacade, notifications, repository);
        Instant now = Instant.parse("2026-03-03T03:10:00Z");

        assertThat(reminder.run(now)).isEqualTo(1);
        verify(notifications)
                .send(eq(ORG), eq(managerUser), eq(NotificationType.RATING_REQUIRED), any(), any(), any());
    }

    // ------------------------------------------------------------------ INVITATION

    @Test
    @DisplayName("INVITATION_CREATED: HR получает ссылку активации (FR-NTF-2, D-102)")
    void invitationCreatedIsSent_FR_NTF_2() {
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        UUID hrUser = UUID.randomUUID();
        UUID invitedUser = UUID.randomUUID();
        when(identityFacade.user(ORG, invitedUser))
                .thenReturn(Optional.of(new IdentityFacade.UserInfo(
                        invitedUser, UUID.randomUUID(), "new@test", Role.EMPLOYEE, UserStatus.INVITED)));
        when(identityFacade.activeUsersByRole(ORG, Role.HR))
                .thenReturn(List.of(user(hrUser, UUID.randomUUID(), Role.HR)));

        new InvitationNotifier(notifications, identityFacade)
                .onUserInvited(new Events.UserInvited(ORG, invitedUser, UUID.randomUUID(), "/app/activate/token"));

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(notifications)
                .send(eq(ORG), eq(hrUser), eq(NotificationType.INVITATION_CREATED), any(), body.capture(), any());
        assertThat(body.getValue()).contains("/app/activate/token");
    }

    // ------------------------------------------------------------------ IMPORT

    @Test
    @DisplayName("IMPORT_FINISHED: путь отправки готов и создаёт in-app запись (D-102)")
    void importFinishedIsSent_FR_NTF_2() {
        NotificationRepository repository = mock(NotificationRepository.class);
        IdentityFacade identityFacade = mock(IdentityFacade.class);
        MailGateway mail = mock(MailGateway.class);
        when(mail.enabled()).thenReturn(false);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        NotificationService service = new NotificationService(repository, identityFacade, mail);
        UUID jobId = UUID.randomUUID();

        service.importFinished(ORG, USER, jobId, "Создано 10, обновлено 2");

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(NotificationType.IMPORT_FINISHED.name());
        assertThat(saved.getValue().getLink()).isEqualTo("/system/import?job=" + jobId);
        assertThat(saved.getValue().isEmailSent()).isFalse();
    }
}
