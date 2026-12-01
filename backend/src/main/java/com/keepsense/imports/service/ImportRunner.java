package com.keepsense.imports.service;

import com.keepsense.audit.AuditEventType;
import com.keepsense.audit.AuditFacade;
import com.keepsense.imports.NotificationSummary;
import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.imports.domain.ImportError;
import com.keepsense.imports.domain.ImportJob;
import com.keepsense.imports.domain.ImportJobStatus;
import com.keepsense.imports.repo.ImportErrorRepository;
import com.keepsense.imports.repo.ImportJobRepository;
import com.keepsense.notifications.NotificationFacade;
import com.keepsense.shared.event.Events;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Асинхронное применение импорта (FR-IMP-5): статусы {@code QUEUED → RUNNING → DONE | FAILED},
 * прогресс в {@code import_job}, ошибки — в {@code import_error}.
 *
 * <p>Каждая строка применяется в своей транзакции: сбой одной строки не откатывает уже загруженные
 * (режим «не прерывать при ошибке» по умолчанию). {@code failFast} останавливает прогон на первой ошибке.
 * По завершении публикуется {@link Events.ImportCompleted} — дальше пересчёт сигналов и риска идёт
 * через дебаунс {@code RiskRecalculationTrigger} (ТЗ 6.4, FR-IMP-7).
 */
@Component
public class ImportRunner {

    private static final Logger log = LoggerFactory.getLogger(ImportRunner.class);
    private static final int PROGRESS_STEP = 25;

    /** Отчёт об ошибках не должен расти бесконечно: храним первые 1000, в ответе — первые 50. */
    static final int STORED_ERRORS_LIMIT = 1000;

    private final ImportJobRepository jobs;
    private final ImportErrorRepository errorRepository;
    private final ImportApplier applier;
    private final ImportContextFactory contextFactory;
    private final AuditFacade auditFacade;
    private final NotificationFacade notificationFacade;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactionTemplate;

    public ImportRunner(
            ImportJobRepository jobs,
            ImportErrorRepository errorRepository,
            ImportApplier applier,
            ImportContextFactory contextFactory,
            AuditFacade auditFacade,
            NotificationFacade notificationFacade,
            ApplicationEventPublisher events,
            TransactionTemplate transactionTemplate) {
        this.jobs = jobs;
        this.errorRepository = errorRepository;
        this.applier = applier;
        this.contextFactory = contextFactory;
        this.auditFacade = auditFacade;
        this.notificationFacade = notificationFacade;
        this.events = events;
        this.transactionTemplate = transactionTemplate;
    }

    @Async("importExecutor")
    public void run(
            UUID jobId,
            ImportEntity entity,
            String fileName,
            ImportParser.ParsedFile parsed,
            boolean failFast,
            UUID actorUserId,
            boolean canReadSalary) {
        ImportJob job = jobs.findById(jobId).orElse(null);
        if (job == null) {
            log.warn("Задача импорта {} не найдена: прогон пропущен", jobId);
            return;
        }
        UUID organizationId = job.getOrganizationId();
        markRunning(jobId, parsed.rows().size());
        Counts counts = new Counts();
        List<ImportError> pendingErrors = new ArrayList<>();
        int[] stored = {0};
        ImportContext ctx = null;
        try {
            ctx = contextFactory.create(organizationId, actorUserId, false, canReadSalary);
            for (ImportParser.ParsedRow row : parsed.rows()) {
                ImportApplier.RowResult result = applyRow(entity, row, ctx);
                counts.add(result);
                if (result.decision() == ImportApplier.Decision.ERROR
                        && stored[0] < STORED_ERRORS_LIMIT) {
                    pendingErrors.add(error(jobId, organizationId, result.row(), result.error()));
                    stored[0]++;
                }
                if (counts.processed() % PROGRESS_STEP == 0) {
                    flush(jobId, counts, pendingErrors);
                }
                if (result.decision() == ImportApplier.Decision.ERROR && failFast) {
                    flush(jobId, counts, pendingErrors);
                    fail(
                            jobId,
                            organizationId,
                            actorUserId,
                            entity,
                            fileName,
                            counts,
                            ctx,
                            "Импорт прерван на строке " + result.row() + ": " + text(result.error()),
                            failFast);
                    return;
                }
            }
            flush(jobId, counts, pendingErrors);
            complete(jobId, organizationId, actorUserId, entity, fileName, counts, ctx);
        } catch (RuntimeException e) {
            log.warn("Импорт {} прерван: {}", jobId, e.getMessage());
            flush(jobId, counts, pendingErrors);
            fail(
                    jobId,
                    organizationId,
                    actorUserId,
                    entity,
                    fileName,
                    counts,
                    ctx,
                    "Импорт прерван: " + messageOf(e),
                    failFast);
        }
    }

    private ImportApplier.RowResult applyRow(
            ImportEntity entity, ImportParser.ParsedRow row, ImportContext ctx) {
        try {
            ImportApplier.RowResult result =
                    transactionTemplate.execute(status -> applier.apply(entity, row, ctx));
            return result == null
                    ? ImportApplier.RowResult.created(row.number())
                    : result;
        } catch (RuntimeException e) {
            log.debug("Строка {} не применена: {}", row.number(), e.getMessage());
            return new ImportApplier.RowResult(
                    row.number(),
                    ImportApplier.Decision.ERROR,
                    new ImportApplier.RowError(null, messageOf(e)));
        }
    }

    // ------------------------------------------------------------------ прогресс

    private void markRunning(UUID jobId, int total) {
        transactionTemplate.executeWithoutResult(status -> jobs.findById(jobId).ifPresent(job -> {
            job.setStatus(ImportJobStatus.RUNNING);
            job.setStartedAt(Instant.now());
            job.setTotal(total);
            jobs.save(job);
        }));
    }

    private void flush(UUID jobId, Counts counts, List<ImportError> pendingErrors) {
        List<ImportError> toSave = pendingErrors.isEmpty() ? List.of() : List.copyOf(pendingErrors);
        pendingErrors.clear();
        transactionTemplate.executeWithoutResult(status -> {
            jobs.findById(jobId).ifPresent(job -> {
                job.setCreatedCount(counts.created);
                job.setUpdatedCount(counts.updated);
                job.setSkippedCount(counts.skipped);
                job.setErrorCount(counts.errors);
                jobs.save(job);
            });
            if (!toSave.isEmpty()) {
                errorRepository.saveAll(toSave);
            }
        });
    }

    private void complete(
            UUID jobId,
            UUID organizationId,
            UUID actorUserId,
            ImportEntity entity,
            String fileName,
            Counts counts,
            ImportContext ctx) {
        java.util.Set<UUID> affected = ctx == null ? java.util.Set.of() : ctx.affectedEmployees();
        transactionTemplate.executeWithoutResult(status -> {
            jobs.findById(jobId).ifPresent(job -> {
                job.setStatus(ImportJobStatus.DONE);
                job.setCreatedCount(counts.created);
                job.setUpdatedCount(counts.updated);
                job.setSkippedCount(counts.skipped);
                job.setErrorCount(counts.errors);
                job.setFinishedAt(Instant.now());
                jobs.save(job);
            });
            events.publishEvent(new Events.ImportCompleted(organizationId, new java.util.LinkedHashSet<>(affected)));
        });
        audit(organizationId, actorUserId, entity, fileName, counts, ImportJobStatus.DONE);
        notify(organizationId, actorUserId, jobId, entity, counts, ImportJobStatus.DONE, null);
        log.info(
                "Импорт {} ({}): создано {}, обновлено {}, пропущено {}, ошибок {}",
                jobId,
                entity.code(),
                counts.created,
                counts.updated,
                counts.skipped,
                counts.errors);
    }

    private void fail(
            UUID jobId,
            UUID organizationId,
            UUID actorUserId,
            ImportEntity entity,
            String fileName,
            Counts counts,
            ImportContext ctx,
            String reason,
            boolean failFast) {
        transactionTemplate.executeWithoutResult(status -> {
            jobs.findById(jobId).ifPresent(job -> {
                job.setStatus(ImportJobStatus.FAILED);
                job.setCreatedCount(counts.created);
                job.setUpdatedCount(counts.updated);
                job.setSkippedCount(counts.skipped);
                job.setErrorCount(Math.max(counts.errors, 1));
                job.setFinishedAt(Instant.now());
                jobs.save(job);
            });
            ImportError error = new ImportError();
            error.setOrganizationId(organizationId);
            error.setImportJobId(jobId);
            error.setRowNumber(0);
            error.setMessage(truncate(reason, 500));
            errorRepository.save(error);
        });
        audit(organizationId, actorUserId, entity, fileName, counts, ImportJobStatus.FAILED);
        notify(organizationId, actorUserId, jobId, entity, counts, ImportJobStatus.FAILED, reason);
        log.warn("Импорт {} завершился ошибкой: {}", jobId, reason);
    }

    // ------------------------------------------------------------------ уведомления и аудит

    private void audit(
            UUID organizationId,
            UUID actorUserId,
            ImportEntity entity,
            String fileName,
            Counts counts,
            ImportJobStatus status) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("entity", entity.code());
        details.put("fileName", fileName);
        details.put("status", status.name());
        details.put("created", counts.created);
        details.put("updated", counts.updated);
        details.put("skipped", counts.skipped);
        details.put("errors", counts.errors);
        try {
            auditFacade.record(
                    organizationId,
                    actorUserId,
                    AuditEventType.IMPORT_COMPLETED,
                    "import",
                    entity.code(),
                    details);
        } catch (RuntimeException e) {
            log.warn("Не удалось записать аудит импорта: {}", e.getMessage());
        }
    }

    private void notify(
            UUID organizationId,
            UUID actorUserId,
            UUID jobId,
            ImportEntity entity,
            Counts counts,
            ImportJobStatus status,
            String reason) {
        if (actorUserId == null) {
            return;
        }
        String summary = NotificationSummary.describe(entity, counts.created, counts.updated, counts.skipped, counts.errors);
        if (reason != null) {
            summary = summary + ". " + reason;
        }
        try {
            notificationFacade.importFinished(organizationId, actorUserId, jobId, summary);
        } catch (RuntimeException e) {
            log.warn("Уведомление о завершении импорта не отправлено: {}", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ мелочи

    private ImportError error(UUID jobId, UUID organizationId, int rowNumber, ImportApplier.RowError error) {
        ImportError entity = new ImportError();
        entity.setOrganizationId(organizationId);
        entity.setImportJobId(jobId);
        entity.setRowNumber(rowNumber);
        entity.setColumnName(error == null ? null : truncate(error.column(), 120));
        entity.setMessage(truncate(error == null ? "Строка не применена" : error.message(), 500));
        return entity;
    }

    private static String text(ImportApplier.RowError error) {
        if (error == null) {
            return "неизвестная ошибка";
        }
        return error.column() == null ? error.message() : error.column() + ": " + error.message();
    }

    private static String messageOf(Throwable throwable) {
        if (throwable == null) {
            return "неизвестная ошибка";
        }
        if (throwable instanceof com.keepsense.shared.error.ApiException api) {
            return api.getMessage();
        }
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** Счётчики прогона: ровно то, что видно в интерфейсе и в отчёте. */
    private static final class Counts {

        private int created;
        private int updated;
        private int skipped;
        private int errors;

        void add(ImportApplier.RowResult result) {
            switch (result.decision()) {
                case CREATED -> created++;
                case UPDATED -> updated++;
                case SKIPPED -> skipped++;
                case ERROR -> errors++;
            }
        }

        int processed() {
            return created + updated + skipped + errors;
        }
    }
}

