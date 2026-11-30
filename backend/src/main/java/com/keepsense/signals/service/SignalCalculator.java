package com.keepsense.signals.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.org.OrgFacade;
import com.keepsense.projects.ProjectsFacade;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.signals.domain.SignalSnapshot;
import com.keepsense.signals.domain.TimeEntry;
import com.keepsense.signals.repo.SignalSnapshotRepository;
import com.keepsense.signals.repo.TimeEntryRepository;
import com.keepsense.signals.service.formula.WorkloadFormula;
import com.keepsense.signals.service.port.OneOnOneStatsPort;
import com.keepsense.signals.service.port.SatisfactionPort;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Расчёт 7 признаков модели (ТЗ 5.1) и сохранение {@code signal_snapshot} (FR-SIG-6).
 *
 * <p>Порядок признаков фиксирован контрактом {@code feature_schema_version = 1}. Для каждого признака
 * хранится отметка «посчитан по факту»; при отсутствии данных подставляется значение по умолчанию
 * из таблицы 5.1 и отметка снимается — так покрытие данных остаётся честным.
 *
 * <p>Признаки 5 и 6 приходят из портов ({@link SatisfactionPort}, {@link OneOnOneStatsPort}):
 * модули опросов и встреч появятся позже, до тех пор значения по умолчанию.
 */
@Service
public class SignalCalculator {

    public static final List<String> FEATURES = List.of(
            "salary_ratio",
            "workload_index",
            "kpi_score",
            "tenure_months",
            "satisfaction",
            "missed_1on1_ratio",
            "overtime_ratio");

    private static final int WORKLOAD_HORIZON_DAYS = 14;
    private static final int OVERTIME_WINDOW_DAYS = 30;
    private static final int SATISFACTION_WINDOW_DAYS = 90;

    private final OrgFacade orgFacade;
    private final ProjectsFacade projectsFacade;
    private final TimeEntryRepository timeEntryRepository;
    private final AbsenceService absenceService;
    private final WorkingCalendar workingCalendar;
    private final KpiCalculator kpiCalculator;
    private final SignalSnapshotRepository snapshotRepository;
    private final ObjectProvider<SatisfactionPort> satisfactionPorts;
    private final ObjectProvider<OneOnOneStatsPort> oneOnOnePorts;
    private final ObjectMapper objectMapper;

    public SignalCalculator(
            OrgFacade orgFacade,
            ProjectsFacade projectsFacade,
            TimeEntryRepository timeEntryRepository,
            AbsenceService absenceService,
            WorkingCalendar workingCalendar,
            KpiCalculator kpiCalculator,
            SignalSnapshotRepository snapshotRepository,
            ObjectProvider<SatisfactionPort> satisfactionPorts,
            ObjectProvider<OneOnOneStatsPort> oneOnOnePorts,
            ObjectMapper objectMapper) {
        this.orgFacade = orgFacade;
        this.projectsFacade = projectsFacade;
        this.timeEntryRepository = timeEntryRepository;
        this.absenceService = absenceService;
        this.workingCalendar = workingCalendar;
        this.kpiCalculator = kpiCalculator;
        this.snapshotRepository = snapshotRepository;
        this.satisfactionPorts = satisfactionPorts;
        this.oneOnOnePorts = oneOnOnePorts;
        this.objectMapper = objectMapper;
    }

    /** Считать признаки и сохранить снимок. */
    @Transactional
    public SignalsFacade.SignalSnapshotView computeAndStore(UUID organizationId, UUID employeeId) {
        SignalsFacade.SignalSnapshotView view = compute(organizationId, employeeId);
        SignalSnapshot snapshot = new SignalSnapshot();
        snapshot.setOrganizationId(organizationId);
        snapshot.setEmployeeId(employeeId);
        snapshot.setComputedAt(view.computedAt());
        snapshot.setFeatures(objectMapper.valueToTree(view.features()));
        snapshot.setMeasured(objectMapper.valueToTree(view.measured()));
        snapshot.setCoverage((short) view.coverage());
        snapshotRepository.save(snapshot);
        return view;
    }

    /** Считать признаки без сохранения снимка (KPI за месяц при этом обновляется — он идемпотентен). */
    @Transactional
    public SignalsFacade.SignalSnapshotView compute(UUID organizationId, UUID employeeId) {
        OrgFacade.EmployeeInfo employee = orgFacade.requireEmployee(organizationId, employeeId);
        ZoneId zone = ZoneId.of(orgFacade.organization(organizationId).timezone());
        LocalDate today = LocalDate.now(zone);

        Map<String, Double> features = new LinkedHashMap<>();
        Map<String, Boolean> measured = new LinkedHashMap<>();

        // 1. salary_ratio — оклад к среднему по грейду, при грейде < 3 человек — по организации.
        double salaryRatio = 1.0;
        boolean salaryMeasured = false;
        if (employee.salary() != null && employee.salary().signum() > 0) {
            List<OrgFacade.EmployeeInfo> withSalary = orgFacade.activeEmployees(organizationId).stream()
                    .filter(candidate -> candidate.salary() != null && candidate.salary().signum() > 0)
                    .toList();
            List<OrgFacade.EmployeeInfo> sameGrade = withSalary.stream()
                    .filter(candidate -> candidate.grade() == employee.grade())
                    .toList();
            List<OrgFacade.EmployeeInfo> base = sameGrade.size() >= 3 ? sameGrade : withSalary;
            double average = base.stream()
                    .mapToDouble(candidate -> candidate.salary().doubleValue())
                    .average()
                    .orElse(0.0);
            if (average > 0) {
                salaryRatio = clamp(employee.salary().doubleValue() / average, 0.3, 3.0);
                salaryMeasured = true;
            }
        }
        put(features, measured, "salary_ratio", round(salaryRatio, 4), salaryMeasured);

        // 2. workload_index — остаток оценок по открытым задачам к ёмкости 14 дней.
        LocalDate workloadTo = today.plusDays(WORKLOAD_HORIZON_DAYS - 1L);
        Set<LocalDate> absencesForWorkload = absenceService.absenceDays(organizationId, employeeId, today, workloadTo);
        BigDecimal capacity14 = workingCalendar.capacity(organizationId, today, workloadTo, absencesForWorkload);
        BigDecimal openHours = BigDecimal.ZERO;
        for (ProjectsFacade.TaskInfo task : projectsFacade.openTasks(organizationId, employeeId)) {
            openHours = openHours.add(WorkloadFormula.remainingEstimate(task.estimateHours(), task.state()));
        }
        boolean workloadMeasured = capacity14.signum() > 0;
        double workloadIndex = workloadMeasured
                ? WorkloadFormula.workloadIndex(openHours, capacity14)
                : WorkloadFormula.DEFAULT_WORKLOAD_INDEX;
        put(features, measured, "workload_index", round(workloadIndex, 4), workloadMeasured);

        // 3. kpi_score — KPI за последний полный месяц.
        YearMonth lastFullMonth = YearMonth.from(today).minusMonths(1);
        SignalsFacade.KpiView kpi = kpiCalculator.computeAndStore(organizationId, employeeId, lastFullMonth);
        boolean kpiMeasured = kpi.computed() && kpi.kpi() != null;
        put(
                features,
                measured,
                "kpi_score",
                kpiMeasured ? round(kpi.kpi(), 2) : KpiCalculator.DEFAULT_KPI_SCORE,
                kpiMeasured);

        // 4. tenure_months — полных месяцев с даты приёма; считается всегда.
        long tenureMonths = employee.hireDate() == null
                ? 0L
                : ChronoUnit.MONTHS.between(employee.hireDate(), today);
        tenureMonths = Math.max(0L, Math.min(600L, tenureMonths));
        put(features, measured, "tenure_months", (double) tenureMonths, true);

        // 5. satisfaction — средняя оценка пульса за 90 дней, нормированная в 0–1.
        SatisfactionPort satisfactionPort =
                satisfactionPorts.orderedStream().findFirst().orElse(null);
        OptionalDouble satisfaction = satisfactionPort == null
                ? OptionalDouble.empty()
                : satisfactionPort.averageLikert(
                        organizationId, employeeId, today.minusDays(SATISFACTION_WINDOW_DAYS - 1L), today);
        boolean satisfactionMeasured = satisfaction.isPresent();
        double satisfactionValue = satisfactionMeasured
                ? clamp((satisfaction.getAsDouble() - 1.0) / 4.0, 0.0, 1.0)
                : 0.5;
        put(features, measured, "satisfaction", round(satisfactionValue, 4), satisfactionMeasured);

        // 6. missed_1on1_ratio — MISSED / (COMPLETED + MISSED) за 90 дней; при < 2 встречах — по умолчанию.
        OneOnOneStatsPort oneOnOnePort = oneOnOnePorts.orderedStream().findFirst().orElse(null);
        OneOnOneStatsPort.Stats stats = oneOnOnePort == null
                ? new OneOnOneStatsPort.Stats(0, 0)
                : oneOnOnePort.stats(
                        organizationId, employeeId, today.minusDays(SATISFACTION_WINDOW_DAYS - 1L), today);
        int interactions = stats.completed() + stats.missed();
        boolean oneOnOneMeasured = interactions >= 2;
        double missedRatio = oneOnOneMeasured ? (double) stats.missed() / interactions : 0.0;
        put(features, measured, "missed_1on1_ratio", round(missedRatio, 4), oneOnOneMeasured);

        // 7. overtime_ratio — переработка за 30 дней к ёмкости 30 дней, без дней отсутствия.
        LocalDate overtimeFrom = today.minusDays(OVERTIME_WINDOW_DAYS - 1L);
        Set<LocalDate> absencesForOvertime =
                absenceService.absenceDays(organizationId, employeeId, overtimeFrom, today);
        BigDecimal capacity30 = workingCalendar.capacity(organizationId, overtimeFrom, today, absencesForOvertime);
        BigDecimal overtime = overtimeHours(
                organizationId, employeeId, overtimeFrom, today, absencesForOvertime);
        boolean overtimeMeasured = capacity30.signum() > 0;
        double overtimeRatio =
                overtimeMeasured ? WorkloadFormula.overtimeRatio(overtime, capacity30) : 0.0;
        put(features, measured, "overtime_ratio", round(overtimeRatio, 4), overtimeMeasured);

        int coverage = (int) measured.values().stream().filter(Boolean::booleanValue).count();
        return new SignalsFacade.SignalSnapshotView(
                organizationId, employeeId, Instant.now(), features, measured, coverage);
    }

    private BigDecimal overtimeHours(
            UUID organizationId,
            UUID employeeId,
            LocalDate from,
            LocalDate to,
            Set<LocalDate> absenceDays) {
        List<TimeEntry> entries =
                timeEntryRepository.findByOrganizationIdAndEmployeeIdAndDateBetween(organizationId, employeeId, from, to);
        if (entries.isEmpty()) {
            return BigDecimal.ZERO;
        }
        Map<LocalDate, BigDecimal> hoursByDay = new HashMap<>();
        for (TimeEntry entry : entries) {
            hoursByDay.merge(entry.getDate(), entry.getHours(), BigDecimal::add);
        }
        Set<LocalDate> workingDays = new HashSet<>(workingCalendar.workingDays(organizationId, from, to));
        BigDecimal norm = workingCalendar.hoursPerDay(organizationId);
        BigDecimal overtime = BigDecimal.ZERO;
        for (Map.Entry<LocalDate, BigDecimal> day : hoursByDay.entrySet()) {
            if (absenceDays.contains(day.getKey())) {
                continue; // часы за отсутствие игнорируются (5.4)
            }
            overtime = overtime.add(
                    WorkloadFormula.overtimeForDay(day.getValue(), norm, workingDays.contains(day.getKey())));
        }
        return overtime;
    }

    private static void put(
            Map<String, Double> features, Map<String, Boolean> measured, String feature, double value, boolean actual) {
        features.put(feature, value);
        measured.put(feature, actual);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
    }
}
