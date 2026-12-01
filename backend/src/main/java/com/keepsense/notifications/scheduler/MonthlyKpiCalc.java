package com.keepsense.notifications.scheduler;

import com.keepsense.notifications.service.RatingReminder;
import com.keepsense.org.OrgFacade;
import com.keepsense.signals.SignalsFacade;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code MonthlyKpiCalc} (ТЗ 6.4): 1-го числа в 03:00 считает KPI за прошедший месяц по всем активным
 * и напоминает руководителям «нужна оценка» до 5-го числа.
 *
 * <p>KPI считает и кэширует {@link SignalsFacade#kpi} — второй реализации формулы нет. Напоминание отправляет
 * {@link RatingReminder}, который сам гасит повтор в том же месяце (проверка журнала уведомлений), поэтому
 * джоб и ежедневное напоминание вместе дают ровно одно письмо за месяц.
 *
 * <p>Живёт в модуле {@code notifications}, потому что там же напоминание: так не возникает зависимости
 * «signals → notifications» ради одной строки.
 */
@Component
public class MonthlyKpiCalc {

    private static final Logger log = LoggerFactory.getLogger(MonthlyKpiCalc.class);

    private final OrgFacade orgFacade;
    private final SignalsFacade signalsFacade;
    private final RatingReminder ratingReminder;

    public MonthlyKpiCalc(OrgFacade orgFacade, SignalsFacade signalsFacade, RatingReminder ratingReminder) {
        this.orgFacade = orgFacade;
        this.signalsFacade = signalsFacade;
        this.ratingReminder = ratingReminder;
    }

    /** Итоги прогона: сколько сотрудников обработано, у скольких KPI посчитан, скольким отправлено напоминание. */
    public record Result(int employees, int computed, int notified) {}

    @Scheduled(cron = "${keepsense.scheduler.monthly-kpi-cron:0 0 3 1 * *}",
            zone = "${keepsense.scheduler.zone:Asia/Bishkek}")
    @SchedulerLock(name = "monthly-kpi-calc", lockAtMostFor = "PT2H", lockAtLeastFor = "PT1M")
    @Transactional
    public void scheduled() {
        run(Instant.now());
    }

    /** Тело джоба: вынесено отдельно, чтобы тест мог вызвать его на фиксированной дате. */
    @Transactional
    public Result run(Instant now) {
        OrgFacade.OrgInfo organization = orgFacade.findOrganization().orElse(null);
        if (organization == null) {
            return new Result(0, 0, 0);
        }
        UUID organizationId = organization.id();
        ZoneId zone = ZoneId.of(organization.timezone());
        YearMonth period = YearMonth.from(LocalDate.ofInstant(now, zone)).minusMonths(1);
        List<UUID> employees = orgFacade.activeEmployeeIds(organizationId);
        int computed = 0;
        for (UUID employeeId : employees) {
            try {
                if (signalsFacade.kpi(organizationId, employeeId, period).isPresent()) {
                    computed++;
                }
            } catch (RuntimeException e) {
                log.warn("KPI за {} не посчитан для {}: {}", period, employeeId, e.getMessage());
            }
        }
        int notified = ratingReminder.run(now);
        log.info(
                "KPI за {}: посчитан у {} из {}, напоминаний об оценке — {}",
                period,
                computed,
                employees.size(),
                notified);
        return new Result(employees.size(), computed, notified);
    }
}
