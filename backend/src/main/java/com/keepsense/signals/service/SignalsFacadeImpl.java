package com.keepsense.signals.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keepsense.settings.SettingsFacade;
import com.keepsense.signals.SignalsFacade;
import com.keepsense.signals.domain.SignalSnapshot;
import com.keepsense.signals.repo.SignalSnapshotRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link SignalsFacade}: точка входа модуля {@code risk} в сигналы. */
@Service
@Transactional(readOnly = true)
public class SignalsFacadeImpl implements SignalsFacade {

    private static final TypeReference<Map<String, Double>> FEATURES_TYPE = new TypeReference<>() {};
    private static final TypeReference<Map<String, Boolean>> MEASURED_TYPE = new TypeReference<>() {};

    private final SignalCalculator signalCalculator;
    private final KpiCalculator kpiCalculator;
    private final ManagerRatingService managerRatingService;
    private final SignalSnapshotRepository snapshotRepository;
    private final SettingsFacade settingsFacade;
    private final ObjectMapper objectMapper;
    private final com.keepsense.signals.repo.TimeEntryRepository timeEntries;
    private final com.keepsense.signals.repo.AbsenceRepository absences;
    private final org.springframework.context.ApplicationEventPublisher events;

    public SignalsFacadeImpl(
            SignalCalculator signalCalculator,
            KpiCalculator kpiCalculator,
            ManagerRatingService managerRatingService,
            SignalSnapshotRepository snapshotRepository,
            SettingsFacade settingsFacade,
            ObjectMapper objectMapper,
            com.keepsense.signals.repo.TimeEntryRepository timeEntries,
            com.keepsense.signals.repo.AbsenceRepository absences,
            org.springframework.context.ApplicationEventPublisher events) {
        this.signalCalculator = signalCalculator;
        this.kpiCalculator = kpiCalculator;
        this.managerRatingService = managerRatingService;
        this.snapshotRepository = snapshotRepository;
        this.settingsFacade = settingsFacade;
        this.objectMapper = objectMapper;
        this.timeEntries = timeEntries;
        this.absences = absences;
        this.events = events;
    }

    @Override
    public java.math.BigDecimal hoursOn(UUID organizationId, UUID employeeId, LocalDate date) {
        if (employeeId == null || date == null) {
            return java.math.BigDecimal.ZERO;
        }
        return timeEntries.findByOrganizationIdAndEmployeeIdAndDateBetween(organizationId, employeeId, date, date).stream()
                .map(com.keepsense.signals.domain.TimeEntry::getHours)
                .filter(java.util.Objects::nonNull)
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
    }

    @Override
    public Optional<SignalSnapshotView> latest(UUID organizationId, UUID employeeId) {
        return snapshotRepository
                .findTopByEmployeeIdAndOrganizationIdOrderByComputedAtDesc(employeeId, organizationId)
                .map(this::toView);
    }

    @Override
    @Transactional
    public SignalSnapshotView computeNow(UUID organizationId, UUID employeeId) {
        return signalCalculator.computeAndStore(organizationId, employeeId);
    }

    @Override
    @Transactional
    public Optional<KpiView> kpi(UUID organizationId, UUID employeeId, YearMonth period) {
        YearMonth month = period == null ? YearMonth.now().minusMonths(1) : period;
        KpiView view = kpiCalculator.computeAndStore(organizationId, employeeId, month);
        return view.computed() ? Optional.of(view) : Optional.empty();
    }

    @Override
    public CoverageSummary coverage(UUID organizationId, Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return new CoverageSummary(0, 0, 0, 0, 0.0, minCoverage(organizationId));
        }
        Map<UUID, SignalSnapshot> latest = new LinkedHashMap<>();
        for (SignalSnapshot snapshot :
                snapshotRepository.findByOrganizationIdAndEmployeeIdInOrderByComputedAtDesc(
                        organizationId, employeeIds)) {
            latest.putIfAbsent(snapshot.getEmployeeId(), snapshot);
        }
        int minCoverage = minCoverage(organizationId);
        int employees = employeeIds.size();
        int sufficient = (int) latest.values().stream()
                .filter(snapshot -> snapshot.getCoverage() >= minCoverage)
                .count();
        int withSnapshot = latest.size();
        double average = employees == 0
                ? 0.0
                : latest.values().stream().mapToInt(SignalSnapshot::getCoverage).sum() / (double) employees;
        double roundedAverage = BigDecimal.valueOf(average).setScale(1, RoundingMode.HALF_UP).doubleValue();
        return new CoverageSummary(
                employees, withSnapshot, sufficient, employees - sufficient, roundedAverage, minCoverage);
    }

    @Override
    public List<UUID> employeesNeedingRating(UUID organizationId, UUID managerEmployeeId, YearMonth period) {
        return managerRatingService.employeesNeedingRating(organizationId, managerEmployeeId, period);
    }

    // ------------------------------------------------------------------ импорт CSV (M6)

    @Override
    @Transactional(readOnly = true)
    public Optional<ImportedTimeEntryView> findImportedTimeEntry(
            UUID organizationId, String externalId, UUID employeeId, LocalDate date, UUID taskId) {
        return lookupTimeEntry(organizationId, externalId, employeeId, date, taskId).map(this::toTimeEntryView);
    }

    @Override
    @Transactional
    public UUID saveImportedTimeEntry(UUID organizationId, UUID existingId, ImportedTimeEntry entry) {
        com.keepsense.signals.domain.TimeEntry entity = existingId == null
                ? new com.keepsense.signals.domain.TimeEntry()
                : timeEntries
                        .findByIdAndOrganizationId(existingId, organizationId)
                        .orElseThrow(() -> com.keepsense.shared.error.ApiException.notFound(
                                "Запись часов не найдена"));
        entity.setOrganizationId(organizationId);
        entity.setEmployeeId(entry.employeeId());
        entity.setDate(entry.date());
        entity.setHours(entry.hours());
        entity.setTaskId(entry.taskId());
        entity.setSource(
                entry.source() == null
                        ? com.keepsense.signals.domain.TimeEntrySource.IMPORT
                        : com.keepsense.signals.domain.TimeEntrySource.valueOf(entry.source()));
        entity.setExternalId(entry.externalId());
        com.keepsense.signals.domain.TimeEntry saved = timeEntries.save(entity);
        events.publishEvent(new com.keepsense.shared.event.Events.TimeEntryChanged(
                organizationId, java.util.Set.of(entry.employeeId())));
        return saved.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ImportedAbsenceView> findImportedAbsence(
            UUID organizationId,
            String externalId,
            UUID employeeId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String type) {
        return lookupAbsence(organizationId, externalId, employeeId, dateFrom, dateTo, type)
                .map(this::toAbsenceView);
    }

    @Override
    @Transactional
    public UUID saveImportedAbsence(UUID organizationId, UUID existingId, ImportedAbsence absence) {
        com.keepsense.signals.domain.Absence entity = existingId == null
                ? new com.keepsense.signals.domain.Absence()
                : absences
                        .findByIdAndOrganizationId(existingId, organizationId)
                        .orElseThrow(() -> com.keepsense.shared.error.ApiException.notFound(
                                "Отсутствие не найдено"));
        entity.setOrganizationId(organizationId);
        entity.setEmployeeId(absence.employeeId());
        entity.setDateFrom(absence.dateFrom());
        entity.setDateTo(absence.dateTo());
        entity.setType(com.keepsense.signals.domain.AbsenceType.valueOf(absence.type()));
        entity.setExternalId(absence.externalId());
        com.keepsense.signals.domain.Absence saved = absences.save(entity);
        events.publishEvent(new com.keepsense.shared.event.Events.AbsenceChanged(
                organizationId, java.util.Set.of(absence.employeeId())));
        return saved.getId();
    }

    private Optional<com.keepsense.signals.domain.TimeEntry> lookupTimeEntry(
            UUID organizationId, String externalId, UUID employeeId, LocalDate date, UUID taskId) {
        if (externalId != null && !externalId.isBlank()) {
            Optional<com.keepsense.signals.domain.TimeEntry> byExternal =
                    timeEntries.findByOrganizationIdAndExternalId(organizationId, externalId.trim());
            if (byExternal.isPresent()) {
                return byExternal;
            }
        }
        if (employeeId == null || date == null) {
            return Optional.empty();
        }
        return taskId == null
                ? timeEntries.findFirstByOrganizationIdAndEmployeeIdAndDateAndTaskIdIsNull(
                        organizationId, employeeId, date)
                : timeEntries.findFirstByOrganizationIdAndEmployeeIdAndDateAndTaskId(
                        organizationId, employeeId, date, taskId);
    }

    private Optional<com.keepsense.signals.domain.Absence> lookupAbsence(
            UUID organizationId,
            String externalId,
            UUID employeeId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String type) {
        if (externalId != null && !externalId.isBlank()) {
            Optional<com.keepsense.signals.domain.Absence> byExternal =
                    absences.findByOrganizationIdAndExternalId(organizationId, externalId.trim());
            if (byExternal.isPresent()) {
                return byExternal;
            }
        }
        if (employeeId == null || dateFrom == null || dateTo == null || type == null) {
            return Optional.empty();
        }
        return absences.findFirstByOrganizationIdAndEmployeeIdAndDateFromAndDateToAndType(
                organizationId,
                employeeId,
                dateFrom,
                dateTo,
                com.keepsense.signals.domain.AbsenceType.valueOf(type));
    }

    private ImportedTimeEntryView toTimeEntryView(com.keepsense.signals.domain.TimeEntry entry) {
        return new ImportedTimeEntryView(
                entry.getId(),
                entry.getEmployeeId(),
                entry.getDate(),
                entry.getHours(),
                entry.getTaskId(),
                entry.getSource() == null ? null : entry.getSource().name(),
                entry.getExternalId());
    }

    private ImportedAbsenceView toAbsenceView(com.keepsense.signals.domain.Absence absence) {
        return new ImportedAbsenceView(
                absence.getId(),
                absence.getEmployeeId(),
                absence.getDateFrom(),
                absence.getDateTo(),
                absence.getType() == null ? null : absence.getType().name(),
                absence.getExternalId());
    }

    private int minCoverage(UUID organizationId) {
        return settingsFacade.risk(organizationId).minCoverage();
    }

    private SignalSnapshotView toView(SignalSnapshot snapshot) {
        return new SignalSnapshotView(
                snapshot.getOrganizationId(),
                snapshot.getEmployeeId(),
                snapshot.getComputedAt(),
                toFeatures(snapshot.getFeatures()),
                toMeasured(snapshot.getMeasured()),
                snapshot.getCoverage());
    }

    private Map<String, Double> toFeatures(JsonNode node) {
        if (node == null || node.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(node, FEATURES_TYPE);
    }

    private Map<String, Boolean> toMeasured(JsonNode node) {
        if (node == null || node.isNull()) {
            return Map.of();
        }
        return objectMapper.convertValue(node, MEASURED_TYPE);
    }
}
