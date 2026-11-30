package com.keepsense.signals.service;

import com.keepsense.org.OrgFacade;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.event.Events;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.Permission;
import com.keepsense.signals.api.RatingDto;
import com.keepsense.signals.domain.ManagerRating;
import com.keepsense.signals.repo.ManagerRatingRepository;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Оценка руководителя (FR-SIG-4): пакетное сохранение за месяц, только своя команда.
 *
 * <p>Период хранится первым числом месяца (CHECK {@code manager_rating_period_chk}); уникальность
 * «сотрудник + период» означает, что повторное сохранение перезаписывает оценку.
 */
@Service
@Transactional
public class ManagerRatingService {

    private final ManagerRatingRepository repository;
    private final AccessPolicy accessPolicy;
    private final OrgFacade orgFacade;
    private final SignalsMapper mapper;
    private final ApplicationEventPublisher events;

    public ManagerRatingService(
            ManagerRatingRepository repository,
            AccessPolicy accessPolicy,
            OrgFacade orgFacade,
            SignalsMapper mapper,
            ApplicationEventPublisher events) {
        this.repository = repository;
        this.accessPolicy = accessPolicy;
        this.orgFacade = orgFacade;
        this.mapper = mapper;
        this.events = events;
    }

    public record Item(UUID employeeId, Integer rating, String comment) {}

    @Transactional(readOnly = true)
    public List<RatingDto> list(String period) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        YearMonth month = period == null || period.isBlank() ? YearMonth.now() : parsePeriod(period);
        Set<UUID> visible = accessPolicy.visibleEmployeeIds(Permission.RATING_WRITE);
        List<ManagerRating> ratings = repository.findByOrganizationIdAndPeriodAndEmployeeIdIn(
                user.organizationId(), month.atDay(1), visible);
        return mapper.toRatingDtos(user.organizationId(), ratings);
    }

    public List<RatingDto> save(String period, List<Item> items) {
        AccessPolicy.CurrentUser user = accessPolicy.currentUser();
        YearMonth month = parsePeriod(period);
        if (items == null || items.isEmpty()) {
            throw ApiException.validation("items", "Список оценок пуст");
        }
        LocalDate periodDate = month.atDay(1);
        List<ManagerRating> saved = new ArrayList<>();
        Set<UUID> affected = new LinkedHashSet<>();
        for (Item item : items) {
            if (item.employeeId() == null) {
                throw ApiException.validation("employeeId", "Укажите сотрудника");
            }
            if (item.rating() == null || item.rating() < 1 || item.rating() > 5) {
                throw ApiException.validation("rating", "Оценка должна быть от 1 до 5");
            }
            String comment = item.comment() == null || item.comment().isBlank()
                    ? null
                    : item.comment().trim();
            if (comment != null && comment.length() > 1000) {
                throw ApiException.validation("comment", "Комментарий длиннее 1000 символов");
            }
            accessPolicy.assertCanAccessEmployee(item.employeeId(), Permission.RATING_WRITE);
            ManagerRating rating = repository
                    .findByEmployeeIdAndPeriodAndOrganizationId(item.employeeId(), periodDate, user.organizationId())
                    .orElseGet(() -> {
                        ManagerRating created = new ManagerRating();
                        created.setOrganizationId(user.organizationId());
                        created.setEmployeeId(item.employeeId());
                        created.setPeriod(periodDate);
                        return created;
                    });
            rating.setRatedBy(user.employeeId());
            rating.setRating(item.rating().shortValue());
            rating.setComment(comment);
            saved.add(repository.save(rating));
            affected.add(item.employeeId());
        }
        events.publishEvent(new Events.ManagerRatingChanged(user.organizationId(), affected));
        return mapper.toRatingDtos(user.organizationId(), saved);
    }

    /**
     * Кто из команды ещё не оценён за период — для напоминания руководителю (ТЗ 6.4, MonthlyKpiCalc)
     * и для экрана «Оценка за месяц» (UX-MG-4).
     */
    @Transactional(readOnly = true)
    public List<UUID> employeesNeedingRating(UUID organizationId, UUID managerEmployeeId, YearMonth period) {
        if (managerEmployeeId == null || period == null) {
            return List.of();
        }
        Set<UUID> team = new LinkedHashSet<>(orgFacade.subordinateIds(organizationId, managerEmployeeId));
        if (team.isEmpty()) {
            return List.of();
        }
        Set<UUID> rated = new LinkedHashSet<>();
        for (ManagerRating rating : repository.findByOrganizationIdAndPeriodAndEmployeeIdIn(
                organizationId, period.atDay(1), team)) {
            rated.add(rating.getEmployeeId());
        }
        return team.stream().filter(employeeId -> !rated.contains(employeeId)).toList();
    }

    /** Период в API — {@code YYYY-MM}; ошибка формата даёт понятное сообщение. */
    public static YearMonth parsePeriod(String period) {
        if (period == null || period.isBlank()) {
            throw ApiException.validation("period", "Укажите период в формате ГГГГ-ММ");
        }
        try {
            return YearMonth.parse(period.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.validation("period", "Период указывается в формате ГГГГ-ММ");
        }
    }
}
