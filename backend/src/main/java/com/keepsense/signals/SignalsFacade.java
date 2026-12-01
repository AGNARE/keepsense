package com.keepsense.signals;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Публичный интерфейс модуля {@code signals} (правило 2 раздела 6.3).
 *
 * <p>Модуль {@code risk} на следующем этапе берёт отсюда готовые признаки, снимок и KPI — сам он
 * сигналы не считает (ТЗ 5.1: значения вычисляет Java-бэкенд, ML получает готовый вектор).
 */
public interface SignalsFacade {

    int FEATURE_SCHEMA_VERSION = 1;

    /** Снимок признаков: значения 7 признаков, отметки «по факту» и покрытие 0–7 (5.1). */
    record SignalSnapshotView(
            UUID organizationId,
            UUID employeeId,
            Instant computedAt,
            Map<String, Double> features,
            Map<String, Boolean> measured,
            int coverage) {}

    /** KPI за месяц (5.3). {@code computed = false} — за месяц нет завершённых задач с указанным сроком. */
    record KpiView(
            UUID employeeId,
            LocalDate period,
            Double kpi,
            Double onTimeRate,
            Double reopenRate,
            Double ratingNorm,
            boolean managerRatingMissing,
            boolean computed,
            Instant computedAt) {}

    /** Сводка покрытия данных по набору сотрудников (5.1, 5.6). */
    record CoverageSummary(
            int employees,
            int withSnapshot,
            int sufficient,
            int insufficient,
            double averageCoverage,
            int minCoverage) {}

    Optional<SignalSnapshotView> latest(UUID organizationId, UUID employeeId);

    /** Считать признаки сейчас и сохранить {@code signal_snapshot} (FR-SIG-6). */
    SignalSnapshotView computeNow(UUID organizationId, UUID employeeId);

    /** KPI за месяц; пусто — данных за период нет. Период по умолчанию — последний полный месяц. */
    Optional<KpiView> kpi(UUID organizationId, UUID employeeId, YearMonth period);

    CoverageSummary coverage(UUID organizationId, Collection<UUID> employeeIds);

    List<UUID> employeesNeedingRating(UUID organizationId, UUID managerEmployeeId, YearMonth period);

    /** Сумма часов сотрудника за день — блок «Часы за сегодня» (FR-HOME-1). */
    java.math.BigDecimal hoursOn(UUID organizationId, UUID employeeId, LocalDate date);

    // ------------------------------------------------------------------
    // Импорт CSV (FR-IMP-1…8). Как и в проектах, организация передаётся явно: импорт идёт
    // в фоновом потоке, где SecurityContext отсутствует.
    // ------------------------------------------------------------------

    /** Текущее состояние записи часов — нужно, чтобы отличить создание от обновления и от «без изменений». */
    record ImportedTimeEntryView(
            UUID id,
            UUID employeeId,
            LocalDate date,
            java.math.BigDecimal hours,
            UUID taskId,
            String source,
            String externalId) {}

    record ImportedTimeEntry(
            UUID employeeId,
            LocalDate date,
            java.math.BigDecimal hours,
            UUID taskId,
            String source,
            String externalId) {}

    /** Запись часов по внешнему ключу, иначе по естественному ключу «сотрудник + дата + задача». */
    Optional<ImportedTimeEntryView> findImportedTimeEntry(
            UUID organizationId, String externalId, UUID employeeId, LocalDate date, UUID taskId);

    UUID saveImportedTimeEntry(UUID organizationId, UUID existingId, ImportedTimeEntry entry);

    record ImportedAbsenceView(
            UUID id, UUID employeeId, LocalDate dateFrom, LocalDate dateTo, String type, String externalId) {}

    record ImportedAbsence(
            UUID employeeId, LocalDate dateFrom, LocalDate dateTo, String type, String externalId) {}

    Optional<ImportedAbsenceView> findImportedAbsence(
            UUID organizationId,
            String externalId,
            UUID employeeId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String type);

    UUID saveImportedAbsence(UUID organizationId, UUID existingId, ImportedAbsence absence);
}
