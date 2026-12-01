package com.keepsense.surveys.service;

import com.keepsense.identity.IdentityFacade;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.notifications.NotificationType;
import com.keepsense.org.OrgFacade;
import com.keepsense.surveys.domain.PulseRound;
import com.keepsense.surveys.domain.PulseSchedule;
import com.keepsense.surveys.domain.PulseTemplate;
import com.keepsense.surveys.repo.PulseRoundRepository;
import com.keepsense.surveys.repo.PulseScheduleRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Создание раундов пульса (FR-SRV-2): по расписанию, с фиксацией числа приглашённых и рассылкой
 * {@code PULSE_ROUND_OPENED} всем активным пользователям с учётной записью.
 */
@Service
@Transactional
public class PulseRoundService {

    private static final Logger log = LoggerFactory.getLogger(PulseRoundService.class);

    private final PulseScheduleRepository schedules;
    private final PulseRoundRepository rounds;
    private final SurveyTemplateService templates;
    private final IdentityFacade identityFacade;
    private final OrgFacade orgFacade;
    private final NotificationFacade notifications;

    public PulseRoundService(
            PulseScheduleRepository schedules,
            PulseRoundRepository rounds,
            SurveyTemplateService templates,
            IdentityFacade identityFacade,
            OrgFacade orgFacade,
            NotificationFacade notifications) {
        this.schedules = schedules;
        this.rounds = rounds;
        this.templates = templates;
        this.identityFacade = identityFacade;
        this.orgFacade = orgFacade;
        this.notifications = notifications;
    }

    /** Открытый сейчас раунд организации. */
    public Optional<PulseRound> openRound(UUID organizationId, Instant now) {
        return rounds.findFirstByOrganizationIdAndOpensAtLessThanEqualAndClosesAtGreaterThanEqualOrderByOpensAtDesc(
                organizationId, now, now);
    }

    /**
     * Создать раунд, если по расписанию пора.
     *
     * @return созданный раунд или пусто, если открывать нечего
     */
    public Optional<PulseRound> ensureRound(UUID organizationId, Instant now) {
        PulseSchedule schedule = schedules.findByOrganizationId(organizationId).orElse(null);
        if (schedule == null) {
            return Optional.empty();
        }
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        LocalDate today = LocalDate.ofInstant(now, zone);
        LocalDate lastOpen = rounds
                .findFirstByOrganizationIdOrderByOpensAtDesc(organizationId)
                .map(round -> LocalDate.ofInstant(round.getOpensAt(), zone))
                .orElse(null);
        if (!PulseRoundPlanner.shouldOpen(schedule, lastOpen, today)) {
            return Optional.empty();
        }
        PulseTemplate template = templates.activeTemplate(organizationId);
        List<IdentityFacade.UserInfo> invited = identityFacade.users(organizationId).stream()
                .filter(user -> user.status() == com.keepsense.identity.domain.UserStatus.ACTIVE)
                .toList();

        PulseRound round = new PulseRound();
        round.setOrganizationId(organizationId);
        round.setTemplateId(template.getId());
        round.setOpensAt(PulseRoundPlanner.opensAt(today, zone));
        round.setClosesAt(PulseRoundPlanner.closesAt(today, schedule.getWindowDays(), zone));
        round.setInvitedCount(invited.size());
        rounds.save(round);

        String link = NotificationType.PULSE_ROUND_OPENED.link(round.getId());
        for (IdentityFacade.UserInfo user : invited) {
            notifications.send(
                    organizationId,
                    user.userId(),
                    NotificationType.PULSE_ROUND_OPENED,
                    NotificationType.PULSE_ROUND_OPENED.defaultTitle(),
                    "Ответьте на " + templates.questions(template).size()
                            + " вопроса до " + LocalDate.ofInstant(round.getClosesAt(), zone) + ".",
                    link);
        }
        log.info("Открыт раунд пульса {} для {} пользователей", round.getId(), invited.size());
        return Optional.of(round);
    }
}
