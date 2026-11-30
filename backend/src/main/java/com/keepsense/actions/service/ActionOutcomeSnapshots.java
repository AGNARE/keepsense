package com.keepsense.actions.service;

import com.keepsense.actions.domain.ActionFollowup;
import com.keepsense.actions.domain.ActionStatus;
import com.keepsense.actions.domain.HrAction;
import com.keepsense.actions.repo.ActionFollowupRepository;
import com.keepsense.actions.repo.HrActionRepository;
import com.keepsense.org.OrgFacade;
import com.keepsense.risk.RiskFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Последующие оценки риска после DONE (FR-ACT-8, 5.10): ежедневно сохраняет {@code action_followup} на 30, 60 и
 * 90 дней со ссылкой на ближайший снимок риска и разницей баллов.
 *
 * <p>Если снимка в пределах допуска нет — запись всё равно создаётся (факт «оценка была невозможна»), но без
 * {@code risk_snapshot_id}: подставлять произвольный снимок нельзя, это исказило бы эффект.
 */
@Component
public class ActionOutcomeSnapshots {

    private static final Logger log = LoggerFactory.getLogger(ActionOutcomeSnapshots.class);
    private static final short[] DAYS = {30, 60, 90};
    private static final Duration SNAPSHOT_TOLERANCE = Duration.ofDays(7);

    private final OrgFacade orgFacade;
    private final HrActionRepository actions;
    private final ActionFollowupRepository followups;
    private final RiskFacade riskFacade;

    public ActionOutcomeSnapshots(
            OrgFacade orgFacade,
            HrActionRepository actions,
            ActionFollowupRepository followups,
            RiskFacade riskFacade) {
        this.orgFacade = orgFacade;
        this.actions = actions;
        this.followups = followups;
        this.riskFacade = riskFacade;
    }

    @Scheduled(
            cron = "${keepsense.scheduler.outcome-snapshots-cron:0 20 3 * * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "action-outcome-snapshots", lockAtMostFor = "PT1H", lockAtLeastFor = "PT1M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /**
     * @param reference «сейчас» для расчёта сроков; параметр вынесен для тестируемости
     * @return число созданных последующих оценок
     */
    @Transactional
    public int run(Instant reference) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return 0;
        }
        return saveFor(organization.id(), reference);
    }

    @Transactional
    public int saveFor(UUID organizationId, Instant reference) {
        List<HrAction> done =
                actions.findByOrganizationIdAndStatusAndDoneAtIsNotNull(organizationId, ActionStatus.DONE);
        int created = 0;
        for (HrAction action : done) {
            for (short days : DAYS) {
                Instant target = action.getDoneAt().plus(Duration.ofDays(days));
                if (reference.isBefore(target)) {
                    continue;
                }
                if (followups.existsByActionIdAndDays(action.getId(), days)) {
                    continue;
                }
                Optional<RiskFacade.RiskView> snapshot =
                        riskFacade.nearestAfter(organizationId, action.getEmployeeId(), target, SNAPSHOT_TOLERANCE);
                ActionFollowup followup = new ActionFollowup();
                followup.setOrganizationId(organizationId);
                followup.setActionId(action.getId());
                followup.setDays(days);
                snapshot.ifPresent(view -> {
                    followup.setRiskSnapshotId(view.snapshotId());
                    Integer before = basisScore(action);
                    if (before != null && view.score() != null) {
                        followup.setScoreDelta((short) (view.score() - before));
                    }
                });
                followups.save(followup);
                created++;
            }
        }
        if (created > 0) {
            log.info("Сохранено последующих оценок действий: {}", created);
        }
        return created;
    }

    private Integer basisScore(HrAction action) {
        if (action.getBasis() == null) {
            return null;
        }
        var score = action.getBasis().path("riskScore");
        return score.isNumber() ? score.asInt() : null;
    }
}