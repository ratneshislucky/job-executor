package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.SubmitJobRequest;
import com.jobexecutor.api.metrics.JobMetrics;
import com.jobexecutor.api.dto.response.JobEventResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.common.model.JobEvent;
import com.jobexecutor.api.repository.JobEventRepository;
import com.jobexecutor.api.repository.JobOutboxRepository;
import com.jobexecutor.api.repository.JobRepository;
import com.jobexecutor.api.repository.JobRunRepository;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.common.exception.IdempotencyConflictException;
import com.jobexecutor.common.exception.JobNotFoundException;
import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.model.JobOutbox;
import com.jobexecutor.common.model.JobRun;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import com.jobexecutor.common.model.enums.JobStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class JobService {

    private final JobRepository jobRepository;
    private final JobRunRepository jobRunRepository;
    private final JobOutboxRepository jobOutboxRepository;
    private final JobEventRepository jobEventRepository;
    private final TenantService tenantService;
    private final IdempotencyService idempotencyService;
    private final RateLimitService rateLimitService;
    private final JobMetrics jobMetrics;

    public JobService(JobRepository jobRepository,
                      JobRunRepository jobRunRepository,
                      JobOutboxRepository jobOutboxRepository,
                      JobEventRepository jobEventRepository,
                      TenantService tenantService,
                      IdempotencyService idempotencyService,
                      RateLimitService rateLimitService,
                      JobMetrics jobMetrics) {
        this.jobRepository = jobRepository;
        this.jobRunRepository = jobRunRepository;
        this.jobOutboxRepository = jobOutboxRepository;
        this.jobEventRepository = jobEventRepository;
        this.tenantService = tenantService;
        this.idempotencyService = idempotencyService;
        this.rateLimitService = rateLimitService;
        this.jobMetrics = jobMetrics;
    }

    @Transactional
    public JobResponse submit(TenantPrincipal principal, String idempotencyKey, SubmitJobRequest request) {
        UUID tenantId = principal.tenantId();

        rateLimitService.checkAndIncrement(tenantId);

        if (idempotencyKey != null) {
            Optional<Job> existing = idempotencyService.resolve(tenantId, idempotencyKey);
            if (existing.isPresent()) {
                Job job = existing.get();
                JobRun latestRun = jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(job.getId()).orElse(null);
                return JobResponse.from(job, latestRun);
            }
        }

        var tenant = tenantService.loadTenantWithConfig(tenantId);
        TenantRetryConfig retryConfig = tenant.getRetryConfig();
        TenantQuotaConfig quotaConfig = tenant.getQuotaConfig();

        var opts = request.options();
        short maxAttempts = opts != null && opts.maxAttempts() != null
                ? opts.maxAttempts().shortValue()
                : (short) retryConfig.getMaxAttempts();
        long baseDelayMs = retryConfig.getBaseDelayMs();
        long maxDelayMs = retryConfig.getMaxDelayMs();
        BackoffStrategy backoffStrategy = retryConfig.getBackoffStrategy();
        boolean jitterEnabled = retryConfig.isJitterEnabled();

        if (opts != null && opts.retryPolicy() != null) {
            var rp = opts.retryPolicy();
            if (rp.baseDelayMs() != null) baseDelayMs = rp.baseDelayMs();
            if (rp.maxDelayMs() != null) maxDelayMs = rp.maxDelayMs();
            if (rp.backoffStrategy() != null) backoffStrategy = rp.backoffStrategy();
            if (rp.jitterEnabled() != null) jitterEnabled = rp.jitterEnabled();
        }

        Instant scheduledAt = opts != null && opts.scheduledAt() != null ? opts.scheduledAt() : Instant.now();
        short priority = opts != null && opts.priority() != null ? opts.priority().shortValue() : (short) 5;

        Job job = new Job();
        job.setTenantId(tenantId);
        job.setIdempotencyKey(idempotencyKey);
        job.setJobType(request.type());
        job.setPayload(request.payload());
        job.setMetadata(opts != null ? opts.metadata() : null);
        job.setScheduledAt(scheduledAt);
        job.setPriority(priority);
        job.setMaxAttempts(maxAttempts);
        job.setBaseDelayMs(baseDelayMs);
        job.setMaxDelayMs(maxDelayMs);
        job.setBackoffStrategy(backoffStrategy);
        job.setJitterEnabled(jitterEnabled);
        job.setStatus(JobStatus.PENDING);
        job.setAttemptsMade((short) 0);

        job = jobRepository.save(job);
        jobMetrics.recordSubmitted(job.getJobType());

        if (idempotencyKey != null) {
            idempotencyService.store(tenantId, idempotencyKey, job.getId(),
                    quotaConfig.getIdempotencyTtlHours());
        }

        JobOutbox outbox = new JobOutbox();
        outbox.setJobId(job.getId());
        outbox.setTenantId(tenantId);
        outbox.setKafkaTopic(quotaConfig.getKafkaJobTopic());
        outbox.setKafkaKey(job.getId().toString());
        outbox.setPayload(buildOutboxPayload(job));
        outbox.setFailCount(0);
        jobOutboxRepository.save(outbox);

        JobEvent submitEvent = new JobEvent();
        submitEvent.setJobId(job.getId());
        submitEvent.setTenantId(tenantId);
        submitEvent.setEventType("SUBMITTED");
        submitEvent.setActor("api");
        jobEventRepository.save(submitEvent);

        return JobResponse.from(job, null);
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(TenantPrincipal principal, UUID jobId) {
        Job job = jobRepository.findByIdAndTenantId(jobId, principal.tenantId())
                .orElseThrow(() -> new JobNotFoundException(jobId));
        JobRun latestRun = jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(jobId).orElse(null);
        return JobResponse.from(job, latestRun);
    }

    @Transactional(readOnly = true)
    public PagedResponse<JobResponse> listJobs(TenantPrincipal principal, String status,
                                               String cursor, int limit) {
        UUID tenantId = principal.tenantId();
        PageRequest pageRequest = PageRequest.of(0, limit + 1);

        Slice<Job> slice;
        if (status != null) {
            JobStatus jobStatus = JobStatus.valueOf(status.toUpperCase());
            slice = jobRepository.findByTenantIdAndStatus(tenantId, jobStatus, pageRequest);
        } else {
            slice = jobRepository.findByTenantId(tenantId, pageRequest);
        }

        List<Job> jobs = slice.getContent();
        boolean hasMore = jobs.size() > limit;
        if (hasMore) {
            jobs = jobs.subList(0, limit);
        }

        List<JobResponse> items = jobs.stream()
                .map(j -> JobResponse.from(j, null))
                .toList();

        String nextCursor = hasMore && !jobs.isEmpty()
                ? encodeCursor(jobs.getLast().getId())
                : null;

        return new PagedResponse<>(items, limit, hasMore, nextCursor);
    }

    @Transactional
    public void cancelJob(TenantPrincipal principal, UUID jobId) {
        Job job = jobRepository.findByIdAndTenantId(jobId, principal.tenantId())
                .orElseThrow(() -> new JobNotFoundException(jobId));

        if (job.getStatus() != JobStatus.PENDING) {
            throw new IllegalStateException("Only PENDING jobs can be cancelled; current status: " + job.getStatus());
        }

        jobRepository.updateStatus(jobId, JobStatus.CANCELLED);

        JobEvent event = new JobEvent();
        event.setJobId(jobId);
        event.setTenantId(principal.tenantId());
        event.setEventType("CANCELLED");
        event.setActor("api");
        jobEventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public List<JobResponse.JobRunSummary> listRuns(TenantPrincipal principal, UUID jobId) {
        if (!jobRepository.existsByIdAndTenantId(jobId, principal.tenantId())) {
            throw new JobNotFoundException(jobId);
        }
        return jobRunRepository.findByJobIdOrderByAttemptNumberAsc(jobId)
                .stream()
                .map(JobResponse.JobRunSummary::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<JobEventResponse> listEvents(TenantPrincipal principal, UUID jobId) {
        if (!jobRepository.existsByIdAndTenantId(jobId, principal.tenantId())) {
            throw new JobNotFoundException(jobId);
        }
        return jobEventRepository.findByJobIdOrderByOccurredAtAsc(jobId)
                .stream()
                .map(JobEventResponse::from)
                .toList();
    }

    private java.util.Map<String, Object> buildOutboxPayload(Job job) {
        return java.util.Map.ofEntries(
                java.util.Map.entry("schemaVersion", 1),
                java.util.Map.entry("jobId", job.getId().toString()),
                java.util.Map.entry("tenantId", job.getTenantId().toString()),
                java.util.Map.entry("jobType", job.getJobType()),
                java.util.Map.entry("payload", job.getPayload()),
                java.util.Map.entry("priority", job.getPriority()),
                java.util.Map.entry("attemptNumber", 1),
                java.util.Map.entry("maxAttempts", job.getMaxAttempts()),
                java.util.Map.entry("baseDelayMs", job.getBaseDelayMs()),
                java.util.Map.entry("maxDelayMs", job.getMaxDelayMs()),
                java.util.Map.entry("backoffStrategy", job.getBackoffStrategy().name()),
                java.util.Map.entry("jitterEnabled", job.isJitterEnabled()),
                java.util.Map.entry("scheduledAt", job.getScheduledAt().toString()),
                java.util.Map.entry("producedAt", java.time.Instant.now().toString())
        );
    }

    private String encodeCursor(UUID id) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(id.toString().getBytes());
    }
}
