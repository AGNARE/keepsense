package com.keepsense.oneonone.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.oneonone.OneOnOneFacade;
import com.keepsense.oneonone.api.CreateOneOnOneRequest;
import com.keepsense.oneonone.api.OneOnOneDto;
import com.keepsense.oneonone.api.UpdateOneOnOneRequest;
import com.keepsense.oneonone.domain.OneOnOne;
import com.keepsense.oneonone.domain.OneOnOneStatus;
import com.keepsense.oneonone.repo.OneOnOneRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Встречи 1:1 (ТЗ 4.5, 8.4): назначение, завершение, отмена, правка и заметки.
 *
 * <p>Заметки видит только автор-организатор (FR-1ON1-4); сотрудник видит свои встречи, руководитель — свою команду,
 * HR — все. Любое изменение публикует {@link Events.OneOnOneChanged} — по нему пересчитывается признак
 * {@code missed_1on1_ratio}.
 */
@Service
@Transactional
public class OneOnOneService implements OneOnOneFacade {

    private static final int MAX_NOTES = 2000;
    private static final int MAX_TOPIC = 500;
    private static final Duration LATE_CONFIRM_WINDOW = Duration.ofDays(14);

    private final OneOnOneRepository meetings;
    private final OrgFacade orgFacade;
    private final IdentityFacade identityFacade;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final NotificationFacade notifications;
    private final ApplicationEventPublisher publisher;

    public OneOnOneService(
            OneOnOneRepository meetings,
            OrgFacade orgFacade,
            IdentityFacade identityFacade,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            NotificationFacade notifications,
            ApplicationEventPublisher publisher) {
        this.meetings = meetings;
        this.orgFacade = orgFacade;
        this.identityFacade = identityFacade;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.notifications = notifications;
        this.publisher = publisher;
    }

    // ------------------------------------------------------------------ чтение

    @Transactional(readOnly = true)
    public List<OneOnOneDto> list(String scope) {
        AuthPrincipal principal = currentUserProvider.require();
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.ONEONONE_READ);
        List<OneOnOne> found = meetings.visible(principal.organizationId(), visible);
        boolean mine = "mine".equalsIgnoreCase(scope);
        List<OneOnOne> filtered = new ArrayList<>();
        for (OneOnOne meeting : found) {
            if (mine && !isParticipant(meeting, principal.employeeId())) {
                continue;
            }
            filtered.add(meeting);
        }
        return toDtos(principal, filtered);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MeetingInfo> forEmployee(UUID organizationId, UUID employeeId, Instant from, Instant to) {
        if (employeeId == null) {
            return List.of();
        }
        List<OneOnOne> found = meetings.visible(organizationId, List.of(employeeId));
        return brief(found, organizationId, from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MeetingInfo> forVisibleEmployees(
            UUID organizationId, Collection<UUID> employeeIds, Instant from, Instant to) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return List.of();
        }
        return brief(meetings.visible(organizationId, employeeIds), organizationId, from, to);
    }

    private List<MeetingInfo> brief(
            List<OneOnOne> found, UUID organizationId, Instant from, Instant to) {
        Map<UUID, String> names = names(organizationId, found);
        List<MeetingInfo> result = new ArrayList<>();
        for (OneOnOne meeting : found) {
            if (meeting.getScheduledAt().isBefore(from) || !meeting.getScheduledAt().isBefore(to)) {
                continue;
            }
            result.add(new MeetingInfo(
                    meeting.getId(),
                    meeting.getEmployeeId(),
                    names.getOrDefault(meeting.getEmployeeId(), ""),
                    meeting.getOrganizerId(),
                    names.getOrDefault(meeting.getOrganizerId(), ""),
                    meeting.getScheduledAt(),
                    meeting.getStatus().name(),
                    meeting.getTopic()));
        }
        return result;
    }

    // ------------------------------------------------------------------ изменения

    public OneOnOneDto create(CreateOneOnOneRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        if (request == null || request.employeeId() == null) {
            throw ApiException.validation("employeeId", "Выберите сотрудника");
        }
        if (request.scheduledAt() == null) {
            throw ApiException.validation("scheduledAt", "Укажите дату и время встречи");
        }
        if (principal.employeeId() == null) {
            throw ApiException.accessDenied("Учётная запись не связана с сотрудником: назначить встречу нельзя");
        }
        if (request.employeeId().equals(principal.employeeId())) {
            throw ApiException.validation("employeeId", "Нельзя назначить встречу 1:1 самому себе");
        }
        accessPolicy.assertCanAccessEmployee(request.employeeId(), Permission.ONEONONE_MANAGE);
        OrgFacade.EmployeeInfo employee = orgFacade
                .findEmployee(principal.organizationId(), request.employeeId())
                .orElseThrow(() -> ApiException.notFound("Сотрудник не найден"));
        if (employee.status() == com.keepsense.org.domain.EmployeeStatus.LEFT) {
            throw new ApiException(
                    ApiErrorCode.ACTION_NOT_AVAILABLE, "Сотрудник со статусом «Ушёл»: встречу назначить нельзя");
        }
        OneOnOne meeting = new OneOnOne();
        meeting.setOrganizationId(principal.organizationId());
        meeting.setEmployeeId(request.employeeId());
        meeting.setOrganizerId(principal.employeeId());
        meeting.setScheduledAt(request.scheduledAt());
        meeting.setTopic(trim(request.topic(), MAX_TOPIC));
        meeting.setStatus(OneOnOneStatus.PLANNED);
        OneOnOne saved = meetings.save(meeting);

        identityFacade
                .userByEmployee(principal.organizationId(), request.employeeId())
                .ifPresent(user -> notifications.send(
                        principal.organizationId(),
                        user.userId(),
                        NotificationType.ONE_ON_ONE_SCHEDULED,
                        NotificationType.ONE_ON_ONE_SCHEDULED.defaultTitle(),
                        saved.getTopic() == null ? "Встреча 1:1" : saved.getTopic(),
                        NotificationType.ONE_ON_ONE_SCHEDULED.link(saved.getId())));
        publish(saved);
        return toDto(principal, saved, names(principal.organizationId(), List.of(saved)));
    }

    public OneOnOneDto complete(UUID id, String notes) {
        AuthPrincipal principal = currentUserProvider.require();
        OneOnOne meeting = require(principal.organizationId(), id);
        assertCanManage(principal, meeting);
        if (meeting.getStatus() != OneOnOneStatus.PLANNED && meeting.getStatus() != OneOnOneStatus.MISSED) {
            throw new ApiException(
                    ApiErrorCode.INVALID_TRANSITION,
                    "Отметить «состоялась» можно только запланированную или пропущенную встречу");
        }
        Instant now = Instant.now();
        boolean late = meeting.getStatus() == OneOnOneStatus.MISSED
                && !now.isAfter(meeting.getScheduledAt().plus(LATE_CONFIRM_WINDOW));
        meeting.setStatus(OneOnOneStatus.COMPLETED);
        meeting.setCompletedAt(now);
        meeting.setLateConfirmed(late);
        if (notes != null) {
            assertOrganizer(principal, meeting, "Заметки к встрече может писать только её автор");
            meeting.setNotes(trim(notes, MAX_NOTES));
        }
        OneOnOne saved = meetings.save(meeting);
        publish(saved);
        return toDto(principal, saved, names(principal.organizationId(), List.of(saved)));
    }

    public OneOnOneDto cancel(UUID id) {
        AuthPrincipal principal = currentUserProvider.require();
        OneOnOne meeting = require(principal.organizationId(), id);
        assertCanManage(principal, meeting);
        if (meeting.getStatus() != OneOnOneStatus.PLANNED) {
            throw new ApiException(
                    ApiErrorCode.INVALID_TRANSITION, "Отменить можно только запланированную встречу");
        }
        meeting.setStatus(OneOnOneStatus.CANCELLED);
        OneOnOne saved = meetings.save(meeting);
        publish(saved);
        return toDto(principal, saved, names(principal.organizationId(), List.of(saved)));
    }

    public OneOnOneDto update(UUID id, UpdateOneOnOneRequest request) {
        AuthPrincipal principal = currentUserProvider.require();
        OneOnOne meeting = require(principal.organizationId(), id);
        assertCanManage(principal, meeting);
        if (meeting.getStatus() != OneOnOneStatus.PLANNED) {
            throw new ApiException(
                    ApiErrorCode.INVALID_TRANSITION, "Менять можно только запланированную встречу");
        }
        if (request != null) {
            if (request.scheduledAt() != null) {
                meeting.setScheduledAt(request.scheduledAt());
            }
            if (request.topic() != null) {
                meeting.setTopic(trim(request.topic(), MAX_TOPIC));
            }
            if (request.notes() != null) {
                assertOrganizer(principal, meeting, "Заметки к встрече может писать только её автор");
                meeting.setNotes(trim(request.notes(), MAX_NOTES));
            }
        }
        OneOnOne saved = meetings.save(meeting);
        publish(saved);
        return toDto(principal, saved, names(principal.organizationId(), List.of(saved)));
    }

    // ------------------------------------------------------------------ служебное для планировщиков

    OneOnOne require(UUID organizationId, UUID id) {
        return meetings
                .findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Встреча не найдена"));
    }

    void assertCanManage(AuthPrincipal principal, OneOnOne meeting) {
        boolean organizer = principal.employeeId() != null && principal.employeeId().equals(meeting.getOrganizerId());
        if (organizer) {
            return;
        }
        if (!accessPolicy.has(Permission.ONEONONE_MANAGE)
                || !accessPolicy.canAccessEmployee(meeting.getEmployeeId(), Permission.ONEONONE_MANAGE)) {
            throw ApiException.accessDenied("Управлять этой встречей может её организатор или HR");
        }
    }

    private void assertOrganizer(AuthPrincipal principal, OneOnOne meeting, String message) {
        if (principal.employeeId() == null || !principal.employeeId().equals(meeting.getOrganizerId())) {
            throw ApiException.accessDenied(message);
        }
    }

    private boolean isParticipant(OneOnOne meeting, UUID employeeId) {
        return employeeId != null
                && (employeeId.equals(meeting.getEmployeeId()) || employeeId.equals(meeting.getOrganizerId()));
    }

    private void publish(OneOnOne meeting) {
        publisher.publishEvent(new Events.OneOnOneChanged(
                meeting.getOrganizationId(),
                Set.of(meeting.getEmployeeId(), meeting.getOrganizerId())));
    }

    // ------------------------------------------------------------------ маппинг

    private List<OneOnOneDto> toDtos(AuthPrincipal principal, List<OneOnOne> found) {
        Map<UUID, String> names = names(principal.organizationId(), found);
        List<OneOnOneDto> result = new ArrayList<>();
        for (OneOnOne meeting : found) {
            result.add(toDto(principal, meeting, names));
        }
        return result;
    }

    private OneOnOneDto toDto(AuthPrincipal principal, OneOnOne meeting, Map<UUID, String> names) {
        boolean author = principal.employeeId() != null && principal.employeeId().equals(meeting.getOrganizerId());
        return new OneOnOneDto(
                meeting.getId(),
                meeting.getEmployeeId(),
                names.getOrDefault(meeting.getEmployeeId(), ""),
                meeting.getOrganizerId(),
                names.getOrDefault(meeting.getOrganizerId(), ""),
                meeting.getScheduledAt(),
                meeting.getTopic(),
                meeting.getStatus().name(),
                author ? meeting.getNotes() : null,
                meeting.getCompletedAt(),
                meeting.isLateConfirmed());
    }

    private Map<UUID, String> names(UUID organizationId, Collection<OneOnOne> found) {
        Map<UUID, String> result = new LinkedHashMap<>();
        List<UUID> ids = new ArrayList<>();
        for (OneOnOne meeting : found) {
            ids.add(meeting.getEmployeeId());
            ids.add(meeting.getOrganizerId());
        }
        if (ids.isEmpty()) {
            return result;
        }
        for (OrgFacade.EmployeeInfo employee : orgFacade.employeesByIds(organizationId, ids)) {
            result.put(employee.id(), employee.fullName());
        }
        return result;
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw ApiException.validation("notes", "Слишком длинный текст: максимум " + max + " символов");
        }
        return trimmed;
    }
}
