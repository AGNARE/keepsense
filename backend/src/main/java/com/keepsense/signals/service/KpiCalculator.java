package com.keepsense.signals.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.signals.domain.KpiRecord;
import com.keepsense.signals.domain.ManagerRating;
import com.keepsense.signals.repo.KpiRecordRepository;
import com.keepsense.signals.repo.ManagerRatingRepository;
import com.keepsense.signals.service.formula.KpiFormula;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * KPI за месяц (ТЗ 5.3, FR-SIG-4): расчёт по задачам, переоткрытиям и оценке руководителя
 * с сохранением в {@code kpi_record}.
 *
 * <p>Правила: {@code on_time_rate} — задачи, завершённые не позже срока, среди завершённых
 * с указанным сроком; {@code reopen_rate} — переоткрытые задачи к завершённым за месяц;
 * {@code rating_norm = (rating − 1)/4}. Если оценки нет — веса перенормируются, запись помечается
 * {@code manager_rating_missing} (решение 16.6). Если завершённых задач нет — KPI не считается
 * «по факту» и запись не создаётся.
 */
@Service
public class KpiCalculator {

    private final ProjectsFacade projectsFacade;
    private final ManagerRatingRepository ratingRepository;
    private final KpiRecordRepository recordRepository;
    private final SettingsFacade settingsFacade;
    private final OrgFacade orgFacade;
    private final ObjectMapper objectMapper;

    public KpiCalculator(
            ProjectsFacade projectsFacade,
            ManagerRatingRepository ratingRepository,
            KpiRecordRepository recordRepository,
            SettingsFacade settingsFacade,
            OrgFacade orgFacade,
            ObjectMapper objectMapper) {
        this.projectsFacade = projectsFacade;
        this.ratingRepository = ratingRepository;
        this.recordRepository = recordRepository;
        this.settingsFacade = settingsFacade;
        this.orgFacade = orgFacade;
        this.objectMapper = objectMapper;
    }

    /** Считает KPI и сохраняет (обновляет) запись за месяц. */
    @Transactional
    public SignalsFacade.KpiView computeAndStore(UUID organizationId, UUID employeeId, YearMonth month) {
        SignalsFacade.KpiView view = compute(organizationId, employeeId, month);
        if (!view.computed()) {
            return view;
        }
        LocalDate period = month.atDay(1);
        KpiRecord record = recordRepository
                .findByEmployeeIdAndPeriodAndOrganizationId(employeeId, period, organizationId)
                .orElseGet(() -> {
                    KpiRecord created = new KpiRecord();
                    created.setOrganizationId(organizationId);
                    created.setEmployeeId(employeeId);
                    created.setPeriod(period);
                    return created;
                });
        record.setKpi(KpiFormula.toBigDecimal(view.kpi(), 2));
        record.setOnTimeRate(KpiFormula.toBigDecimal(view.onTimeRate(), 4));
        record.setReopenRate(KpiFormula.toBigDecimal(view.reopenRate(), 4));
        record.setRatingNorm(
                view.ratingNorm() == null ? null : KpiFormula.toBigDecimal(view.ratingNorm(), 4));
        record.setWeights(weightsNode(organizationId, view.managerRatingMissing(), view.ratingNorm()));
        record.setManagerRatingMissing(view.managerRatingMissing());
        record.setComputedAt(view.computedAt());
        recordRepository.save(record);
        return view;
    }

    /** Чистый расчёт без записи в БД. */
    @Transactional(readOnly = true)
    public SignalsFacade.KpiView compute(UUID organizationId, UUID employeeId, YearMonth month) {
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        Instant from = month.atDay(1).atStartOfDay(zone).toInstant();
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
        Instant now = Instant.now();

        List<ProjectsFacade.TaskInfo> completed = projectsFacade.completedBetween(organizationId, employeeId, from, to);
        List<ProjectsFacade.TaskInfo> completedWithDueDate = completed.stream()
                .filter(task -> task.dueDate() != null && task.completedAt() != null)
                .toList();
        if (completedWithDueDate.isEmpty()) {
            return new SignalsFacade.KpiView(
                    employeeId, month.atDay(1), null, null, null, null, false, false, now);
        }
        long onTime = completedWithDueDate.stream()
                .filter(task -> !task.completedAt().atZone(zone).toLocalDate().isAfter(task.dueDate()))
                .count();
        double onTimeRate = (double) onTime / completedWithDueDate.size();
        int reopened = projectsFacade.reopenedTasksBetween(organizationId, employeeId, from, to);
        double reopenRate = KpiFormula.reopenRate(reopened, completed.size());

        Optional<ManagerRating> rating =
                ratingRepository.findByEmployeeIdAndPeriodAndOrganizationId(employeeId, month.atDay(1), organizationId);
        Double ratingNorm = rating.map(value -> KpiFormula.ratingNorm(value.getRating())).orElse(null);

        SettingsFacade.KpiSettings weights = settingsFacade.kpi(organizationId);
        KpiFormula.Result result = KpiFormula.compute(
                onTimeRate,
                reopenRate,
                ratingNorm,
                weights.weightTime(),
                weights.weightReopen(),
                weights.weightRating());
        return new SignalsFacade.KpiView(
                employeeId,
                month.atDay(1),
                result.kpi(),
                onTimeRate,
                reopenRate,
                ratingNorm,
                result.managerRatingMissing(),
                true,
                now);
    }

    /** Последний сохранённый KPI сотрудника. */
    @Transactional(readOnly = true)
    public Optional<SignalsFacade.KpiView> latest(UUID organizationId, UUID employeeId) {
        return recordRepository
                .findTopByEmployeeIdOrderByPeriodDesc(employeeId)
                .filter(record -> organizationId.equals(record.getOrganizationId()))
                .map(this::toView);
    }

    private SignalsFacade.KpiView toView(KpiRecord record) {
        return new SignalsFacade.KpiView(
                record.getEmployeeId(),
                record.getPeriod(),
                record.getKpi() == null ? null : record.getKpi().doubleValue(),
                record.getOnTimeRate() == null ? null : record.getOnTimeRate().doubleValue(),
                record.getReopenRate() == null ? null : record.getReopenRate().doubleValue(),
                record.getRatingNorm() == null ? null : record.getRatingNorm().doubleValue(),
                record.isManagerRatingMissing(),
                true,
                record.getComputedAt());
    }

    private JsonNode weightsNode(UUID organizationId, boolean managerRatingMissing, Double ratingNorm) {
        SettingsFacade.KpiSettings weights = settingsFacade.kpi(organizationId);
        KpiFormula.Result result = KpiFormula.compute(
                0.0,
                0.0,
                ratingNorm,
                weights.weightTime(),
                weights.weightReopen(),
                weights.weightRating());
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("time", result.weights().time());
        node.put("reopen", result.weights().reopen());
        node.put("rating", result.weights().rating());
        node.put("managerRatingMissing", managerRatingMissing);
        return objectMapper.valueToTree(node);
    }

    /** Значение KPI для признака модели: по факту или 60 по умолчанию (5.1, п. 3). */
    public static final double DEFAULT_KPI_SCORE = 60.0;

    static BigDecimal round(BigDecimal value) {
        return value == null ? null : value.setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
