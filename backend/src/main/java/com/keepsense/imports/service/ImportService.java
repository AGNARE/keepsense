package com.keepsense.imports.service;

import com.keepsense.imports.ImportsFacade;
import com.keepsense.imports.api.ImportDryRunDto;
import com.keepsense.imports.api.ImportErrorDto;
import com.keepsense.imports.api.ImportJobDto;
import com.keepsense.imports.domain.ImportEntity;
import com.keepsense.imports.domain.ImportError;
import com.keepsense.imports.domain.ImportJob;
import com.keepsense.imports.domain.ImportJobStatus;
import com.keepsense.imports.repo.ImportErrorRepository;
import com.keepsense.imports.repo.ImportJobRepository;
import com.keepsense.shared.error.ApiErrorCode;
import com.keepsense.shared.error.ApiException;
import com.keepsense.shared.security.AccessPolicy;
import com.keepsense.shared.security.AuthPrincipal;
import com.keepsense.shared.security.CurrentUserProvider;
import com.keepsense.shared.security.Permission;
import com.keepsense.shared.web.PageQuery;
import com.keepsense.shared.web.PageResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Импорт CSV (FR-IMP-1…8): шаблоны, пробный прогон, постановка задачи, история, отчёт об ошибках.
 *
 * <p>Права проверяются здесь, а не только на контроллере: {@code import.run} + право записи сущности
 * ({@code employee.write}, {@code task.write}, {@code timeentry.write}, {@code absence.write}); импорт окладов
 * дополнительно требует {@code salary.read} и пишется в аудит ({@code SALARY_VIEWED}).
 *
 * <p>Домен не читается напрямую: только через фасады модулей. Экспорта доменных данных нет — только отчёт
 * об ошибках импорта (ТЗ 1.7).
 */
@Service
public class ImportService implements ImportsFacade {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private static final int DRY_RUN_ERRORS_LIMIT = 50;
    private static final int FILE_NAME_LIMIT = 300;

    private final ImportJobRepository jobs;
    private final ImportErrorRepository errors;
    private final ImportApplier applier;
    private final ImportRunner runner;
    private final ImportContextFactory contextFactory;
    private final AccessPolicy accessPolicy;
    private final CurrentUserProvider currentUserProvider;
    private final TransactionTemplate transactionTemplate;

    public ImportService(
            ImportJobRepository jobs,
            ImportErrorRepository errors,
            ImportApplier applier,
            ImportRunner runner,
            ImportContextFactory contextFactory,
            AccessPolicy accessPolicy,
            CurrentUserProvider currentUserProvider,
            TransactionTemplate transactionTemplate) {
        this.jobs = jobs;
        this.errors = errors;
        this.applier = applier;
        this.runner = runner;
        this.contextFactory = contextFactory;
        this.accessPolicy = accessPolicy;
        this.currentUserProvider = currentUserProvider;
        this.transactionTemplate = transactionTemplate;
    }

    /** Кто выполняет импорт: организация, пользователь для уведомления и флаг доступа к окладам. */
    private record Actor(UUID organizationId, UUID userId, boolean canReadSalary) {}

    // ------------------------------------------------------------------ шаблоны

    public String template(ImportEntity entity) {
        return ImportSchema.of(entity).templateCsv();
    }

    // ------------------------------------------------------------------ пробный прогон

    @Transactional(readOnly = true)
    public ImportDryRunDto dryRun(ImportEntity entity, MultipartFile file) {
        Actor actor = requireRights(entity);
        ImportParser.ParsedFile parsed = ImportParser.parse(read(file), entity);
        requireSalaryRight(entity, parsed.columns(), actor);
        ImportContext ctx = context(actor, true);
        List<ImportErrorDto> errors = new ArrayList<>();
        int created = 0;
        int updated = 0;
        int skipped = 0;
        for (ImportParser.ParsedRow row : parsed.rows()) {
            ImportApplier.RowResult result = applier.apply(entity, row, ctx);
            switch (result.decision()) {
                case CREATED -> created++;
                case UPDATED -> updated++;
                case SKIPPED -> skipped++;
                case ERROR -> {
                    if (errors.size() < DRY_RUN_ERRORS_LIMIT) {
                        errors.add(new ImportErrorDto(
                                result.row(),
                                result.error() == null ? null : result.error().column(),
                                result.error() == null ? "Строка не применена" : result.error().message()));
                    }
                }
            }
        }
        return new ImportDryRunDto(
                null,
                parsed.rows().size(),
                created,
                updated,
                skipped,
                List.copyOf(errors),
                parsed.columns(),
                parsed.unmappedColumns());
    }

    // ------------------------------------------------------------------ применение

    @Transactional
    public ImportJobDto start(ImportEntity entity, MultipartFile file, boolean failFast) {
        Actor actor = requireRights(entity);
        byte[] content = read(file);
        ImportParser.ParsedFile parsed = ImportParser.parse(content, entity);
        requireSalaryRight(entity, parsed.columns(), actor);

        ImportJob job = new ImportJob();
        job.setOrganizationId(actor.organizationId());
        job.setEntity(entity);
        job.setFileName(fileName(file, entity));
        job.setStatus(ImportJobStatus.QUEUED);
        job.setCreatedBy(actor.userId());
        job.setTotal(parsed.rows().size());
        ImportJob saved = jobs.save(job);

        // Файл живёт в памяти процесса: import_job хранит итоги и прогресс, но не содержимое.
        // Поэтому задача запускается строго после коммита строки задачи — иначе фоновый поток её не увидит.
        Runnable launch = () -> runner.run(
                saved.getId(), entity, saved.getFileName(), parsed, failFast, actor.userId(), actor.canReadSalary());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    launch.run();
                }
            });
        } else {
            launch.run();
        }
        return toDto(saved);
    }

    /** Импорт, прерванный перезапуском, не может продолжиться: байты файла не сохранены. Честно помечаем FAILED. */
    @EventListener(ApplicationReadyEvent.class)
    public void closeInterruptedJobs() {
        List<ImportJob> interrupted = jobs.findByStatusIn(List.of(ImportJobStatus.QUEUED, ImportJobStatus.RUNNING));
        if (interrupted.isEmpty()) {
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            for (ImportJob job : interrupted) {
                job.setStatus(ImportJobStatus.FAILED);
                job.setFinishedAt(Instant.now());
                jobs.save(job);
                ImportError error = new ImportError();
                error.setOrganizationId(job.getOrganizationId());
                error.setImportJobId(job.getId());
                error.setRowNumber(0);
                error.setMessage("Импорт прерван перезапуском сервера: загрузите файл повторно");
                errors.save(error);
            }
        });
        log.warn("Помечены как FAILED {} незавершённых импортов", interrupted.size());
    }

    // ------------------------------------------------------------------ история и отчёт

    @Transactional(readOnly = true)
    public PageResponse<ImportJobDto> list(Integer page, Integer size) {
        UUID organizationId = currentUserProvider.require().organizationId();
        requireImportRun();
        PageQuery pageQuery = PageQuery.of(page, size, null);
        return PageResponse.of(
                jobs.findByOrganizationIdOrderByCreatedAtDesc(organizationId, pageQuery.toPageable())
                        .map(this::toDto));
    }

    @Transactional(readOnly = true)
    public ImportJobDto.Detail get(UUID jobId) {
        UUID organizationId = currentUserProvider.require().organizationId();
        requireImportRun();
        ImportJob job = requireJob(organizationId, jobId);
        List<ImportErrorDto> jobErrors = errors.findTop50ByImportJobIdOrderByRowNumberAscIdAsc(jobId).stream()
                .map(entry -> new ImportErrorDto(entry.getRowNumber(), entry.getColumnName(), entry.getMessage()))
                .toList();
        return ImportJobDto.Detail.of(toDto(job), jobErrors);
    }

    /** Отчёт об ошибках CSV (FR-IMP-8). Экспорт доменных данных не делается — это отчёт импорта. */
    @Transactional(readOnly = true)
    public String report(UUID jobId) {
        UUID organizationId = currentUserProvider.require().organizationId();
        requireImportRun();
        requireJob(organizationId, jobId);
        List<ImportError> entries = errors.findByImportJobIdOrderByRowNumberAscIdAsc(jobId);
        StringBuilder builder = new StringBuilder("Строка,Колонка,Ошибка\r\n");
        for (ImportError entry : entries) {
            builder.append(entry.getRowNumber())
                    .append(',')
                    .append(csv(entry.getColumnName()))
                    .append(',')
                    .append(csv(entry.getMessage()))
                    .append("\r\n");
        }
        return builder.toString();
    }

    /** Последний импорт организации — для блока HR «Данные и опросы» (FR-HOME-1, FR-IMP-8). */
    @Override
    @Transactional(readOnly = true)
    public Optional<ImportJobSummary> latest(UUID organizationId) {
        return jobs.findFirstByOrganizationIdOrderByCreatedAtDesc(organizationId)
                .map(job -> new ImportJobSummary(
                        job.getId(),
                        job.getEntity().code(),
                        job.getEntity().titleRu(),
                        job.getFileName(),
                        job.getStatus().name(),
                        job.getTotal(),
                        job.getCreatedCount(),
                        job.getUpdatedCount(),
                        job.getSkippedCount(),
                        job.getErrorCount(),
                        job.getCreatedAt(),
                        job.getFinishedAt()));
    }

    // ------------------------------------------------------------------ внутреннее

    private ImportContext context(Actor actor, boolean dryRun) {
        return contextFactory.create(actor.organizationId(), actor.userId(), dryRun, actor.canReadSalary());
    }

    private Actor requireRights(ImportEntity entity) {
        AuthPrincipal principal = currentUserProvider.require();
        requireImportRun();
        if (!accessPolicy.has(entity.writePermission())) {
            throw ApiException.accessDenied("Для импорта «" + entity.titleRu() + "» нужно право "
                    + entity.writePermission().code());
        }
        return new Actor(
                principal.organizationId(),
                principal.userId(),
                accessPolicy.has(Permission.SALARY_READ));
    }

    private void requireImportRun() {
        if (!accessPolicy.has(Permission.IMPORT_RUN)) {
            throw ApiException.accessDenied("Нет права на импорт данных");
        }
    }

    /** FR-IMP-6: импорт окладов доступен только тем, у кого есть {@code salary.read}; обращение — в аудит. */
    private void requireSalaryRight(ImportEntity entity, List<String> columns, Actor actor) {
        if (entity == ImportEntity.EMPLOYEES && columns.contains("salary") && !actor.canReadSalary()) {
            throw ApiException.accessDenied("Импорт сотрудников с окладом доступен только HR: нет права salary.read");
        }
    }

    private byte[] read(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(ApiErrorCode.IMPORT_INVALID_FORMAT, "Файл не передан или пустой");
        }
        if (file.getSize() > ImportParser.MAX_BYTES) {
            throw new ApiException(
                    ApiErrorCode.IMPORT_TOO_LARGE,
                    "Файл больше 10 МБ. Разделите его на части — импорт ограничен 10 МБ и 50 000 строк");
        }
        try {
            byte[] content = file.getBytes();
            ImportParser.assertSize(content.length);
            return content;
        } catch (IOException e) {
            throw new ApiException(ApiErrorCode.IMPORT_INVALID_FORMAT, "Не удалось прочитать файл");
        }
    }

    private String fileName(MultipartFile file, ImportEntity entity) {
        String original = file.getOriginalFilename();
        String name = original == null || original.isBlank() ? entity.code() + ".csv" : original;
        return name.length() <= FILE_NAME_LIMIT ? name : name.substring(0, FILE_NAME_LIMIT);
    }

    private ImportJob requireJob(UUID organizationId, UUID jobId) {
        return jobs.findByIdAndOrganizationId(jobId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Импорт не найден"));
    }

    private ImportJobDto toDto(ImportJob job) {
        return new ImportJobDto(
                job.getId(),
                job.getEntity().code(),
                job.getEntity().titleRu(),
                job.getFileName(),
                job.getStatus().name(),
                job.getCreatedBy(),
                job.getTotal(),
                job.getCreatedCount(),
                job.getUpdatedCount(),
                job.getSkippedCount(),
                job.getErrorCount(),
                job.progress(),
                job.getCreatedAt(),
                job.getStartedAt(),
                job.getFinishedAt());
    }

    private static String csv(String value) {
        if (value == null) {
            return "";
        }
        String text = value.replace("\r", " ").replace("\n", " ");
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}


