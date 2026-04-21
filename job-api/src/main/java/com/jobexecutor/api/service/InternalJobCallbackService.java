package com.jobexecutor.api.service;

import com.jobexecutor.api.metrics.JobMetrics;
import com.jobexecutor.api.repository.DlqEntryRepository;
import com.jobexecutor.api.repository.JobEventRepository;
import com.jobexecutor.api.repository.JobRepository;
import com.jobexecutor.api.repository.JobRunRepository;
import com.jobexecutor.common.exception.JobNotFoundException;
import com.jobexecutor.common.model.DlqEntry;
import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.model.JobEvent;
import com.jobexecutor.common.model.JobRun;
import com.jobexecutor.common.model.enums.JobStatus;
import com.jobexecutor.common.model.enums.RunOutcome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Processes status-transition callbacks posted by job-worker nodes via /internal/jobs/*.
 *
 * State machine:
 *   PENDING  → RUNNING   (markRunning)
 *   RUNNING  → COMPLETED (markCompleted)
 *   RUNNING  → PENDING   (scheduleRetry — re-queued via outbox by scheduler)
 *   RUNNING  → DEAD      (markDead)
 */
@Service
public class InternalJobCallbackService {

    private static final Logger log = LoggerFactory.getLogger(InternalJobCallbackService.class);

    private final JobRepository jobRepository;
    private final JobRunRepository jobRunRepository;
    private final JobEventRepository jobEventRepository;
    private final DlqEntryRepository dlqEntryRepository;
    private final JobMetrics jobMetrics;

    public InternalJobCallbackService(JobRepository jobRepository,
                                      JobRunRepository jobRunRepository,
                                      JobEventRepository jobEventRepository,
                                      DlqEntryRepository dlqEntryRepository,
                                      JobMetrics jobMetrics) {
        this.jobRepository      = jobRepository;
        this.jobRunRepository   = jobRunRepository;
        this.jobEventRepository = jobEventRepository;
        this.dlqEntryRepository = dlqEntryRepository;
        this.jobMetrics         = jobMetrics;
    }

    @Transactional
    public void markRunning(UUID jobId, String workerId, int attemptNumber) {
        Job job = requireJob(jobId);
        log.info("Job marked RUNNING: jobId={} workerId={} attempt={}", jobId, workerId, attemptNumber);

        int updated = jobRepository.markRunningIfEligible(jobId, JobStatus.RUNNING,
                List.of(JobStatus.DEAD, JobStatus.COMPLETED, JobStatus.CANCELLED));
        if (updated == 0) {
            log.warn("Rejecting markRunning for jobId={} — already in terminal state", jobId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Job is in a terminal state");
        }
        jobRepository.incrementAttemptsMade(jobId);

        JobRun run = new JobRun();
        run.setJobId(jobId);
        run.setTenantId(job.getTenantId());
        run.setAttemptNumber((short) attemptNumber);
        run.setWorkerId(workerId);
        run.setOutcome(RunOutcome.RUNNING);
        jobRunRepository.save(run);

        recordEvent(jobId, job.getTenantId(), "RUNNING", workerId,
                Map.of("attemptNumber", attemptNumber));
    }

    @Transactional
    public void markCompleted(UUID jobId, Map<String, Object> result) {
        Job job = requireJob(jobId);
        log.info("Job marked COMPLETED: jobId={}", jobId);

        jobRepository.updateStatus(jobId, JobStatus.COMPLETED);

        jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(jobId).ifPresent(run -> {
            run.setOutcome(RunOutcome.SUCCEEDED);
            run.setFinishedAt(Instant.now());
            run.setResult(result);
            jobRunRepository.save(run);
        });

        jobMetrics.recordCompleted(job.getJobType(), job.getCreatedAt());
        recordEvent(jobId, job.getTenantId(), "COMPLETED", "system", null);
    }

    @Transactional
    public void scheduleRetry(UUID jobId, String errorMessage, long delayMs, int attemptNumber) {
        Job job = requireJob(jobId);
        log.info("Job retry scheduled: jobId={} attempt={} delayMs={}", jobId, attemptNumber, delayMs);

        Instant nextAttemptAt = Instant.now().plusMillis(delayMs);
        jobRepository.updateStatusAndNextAttemptAt(jobId, JobStatus.PENDING, nextAttemptAt);

        jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(jobId).ifPresent(run -> {
            run.setOutcome(RunOutcome.FAILED);
            run.setFinishedAt(Instant.now());
            run.setErrorMessage(errorMessage);
            jobRunRepository.save(run);
        });

        jobMetrics.recordRetried(job.getJobType());
        Map<String, Object> detail = new HashMap<>();
        detail.put("attemptNumber", attemptNumber);
        detail.put("delayMs", delayMs);
        if (errorMessage != null) detail.put("errorMessage", errorMessage);
        recordEvent(jobId, job.getTenantId(), "RETRY_SCHEDULED", "system", detail);
    }

    @Transactional
    public void markDead(UUID jobId, String errorMessage) {
        Job job = requireJob(jobId);
        log.warn("Job marked DEAD: jobId={} error={}", jobId, errorMessage);

        jobRepository.updateStatus(jobId, JobStatus.DEAD);

        jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(jobId).ifPresent(run -> {
            run.setOutcome(RunOutcome.FAILED);
            run.setFinishedAt(Instant.now());
            run.setErrorMessage(errorMessage);
            jobRunRepository.save(run);
        });

        DlqEntry dlqEntry = new DlqEntry();
        dlqEntry.setJobId(jobId);
        dlqEntry.setTenantId(job.getTenantId());
        dlqEntry.setJobType(job.getJobType());
        dlqEntry.setPayload(job.getPayload());
        dlqEntry.setTotalAttempts(job.getAttemptsMade());
        dlqEntry.setFinalError(errorMessage);
        dlqEntryRepository.save(dlqEntry);

        jobMetrics.recordDead(job.getJobType());
        Map<String, Object> detail = new HashMap<>();
        if (errorMessage != null) detail.put("errorMessage", errorMessage);
        recordEvent(jobId, job.getTenantId(), "DEAD", "system", detail.isEmpty() ? null : detail);
    }

    private Job requireJob(UUID jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> new JobNotFoundException(jobId));
    }

    private void recordEvent(UUID jobId, UUID tenantId, String eventType,
                             String actor, Map<String, Object> detail) {
        JobEvent event = new JobEvent();
        event.setJobId(jobId);
        event.setTenantId(tenantId);
        event.setEventType(eventType);
        event.setActor(actor);
        event.setDetail(detail);
        jobEventRepository.save(event);
    }
}
