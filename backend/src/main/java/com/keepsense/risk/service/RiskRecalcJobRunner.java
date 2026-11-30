package com.keepsense.risk.service;

import com.keepsense.risk.domain.RiskRecalcJob;
import com.keepsense.risk.domain.RiskTrigger;
import com.keepsense.risk.repo.RiskRecalcJobRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Асинхронный массовый пересчёт (FR-RSK-2в): каждая запись — в своей транзакции, прогресс обновляется по ходу.
 * Идемпотентен: повторный запуск просто пересчитывает снимки.
 */
@Component
public class RiskRecalcJobRunner {

    private static final Logger log = LoggerFactory.getLogger(RiskRecalcJobRunner.class);
    private static final int PROGRESS_STEP = 10;

    private final RiskService riskService;
    private final RiskRecalcJobRepository jobRepository;
    private final TransactionTemplate transactionTemplate;

    public RiskRecalcJobRunner(
            RiskService riskService,
            RiskRecalcJobRepository jobRepository,
            TransactionTemplate transactionTemplate) {
        this.riskService = riskService;
        this.jobRepository = jobRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Async("riskExecutor")
    public void run(UUID jobId, UUID organizationId, List<UUID> employeeIds) {
        update(jobId, job -> job.setStatus(RiskRecalcJob.Status.RUNNING));
        int processed = 0;
        int failed = 0;
        for (UUID employeeId : employeeIds) {
            try {
                transactionTemplate.executeWithoutResult(
                        status -> riskService.recalculate(organizationId, employeeId, RiskTrigger.MANUAL));
                processed++;
            } catch (RuntimeException e) {
                failed++;
                log.warn("Не удалось пересчитать сотрудника {}: {}", employeeId, e.getMessage());
            }
            if ((processed + failed) % PROGRESS_STEP == 0) {
                int currentProcessed = processed;
                int currentFailed = failed;
                update(jobId, job -> {
                    job.setProcessed(currentProcessed);
                    job.setFailed(currentFailed);
                });
            }
        }
        int finalProcessed = processed;
        int finalFailed = failed;
        update(jobId, job -> {
            job.setProcessed(finalProcessed);
            job.setFailed(finalFailed);
            job.setStatus(RiskRecalcJob.Status.DONE);
            job.setFinishedAt(Instant.now());
        });
    }

    private void update(UUID jobId, java.util.function.Consumer<RiskRecalcJob> mutator) {
        transactionTemplate.executeWithoutResult(status -> jobRepository.findById(jobId).ifPresent(job -> {
            mutator.accept(job);
            jobRepository.save(job);
        }));
    }
}
