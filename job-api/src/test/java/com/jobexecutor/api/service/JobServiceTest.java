package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.JobOptions;
import com.jobexecutor.api.dto.request.RetryPolicyRequest;
import com.jobexecutor.api.dto.request.SubmitJobRequest;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.metrics.JobMetrics;
import com.jobexecutor.api.repository.JobEventRepository;
import com.jobexecutor.api.repository.JobOutboxRepository;
import com.jobexecutor.api.repository.JobRepository;
import com.jobexecutor.api.repository.JobRunRepository;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.common.exception.JobNotFoundException;
import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import com.jobexecutor.common.model.enums.JobStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock JobRepository jobRepository;
    @Mock JobRunRepository jobRunRepository;
    @Mock JobOutboxRepository jobOutboxRepository;
    @Mock JobEventRepository jobEventRepository;
    @Mock TenantService tenantService;
    @Mock IdempotencyService idempotencyService;
    @Mock RateLimitService rateLimitService;
    @Mock JobMetrics jobMetrics;

    @InjectMocks JobService jobService;

    private TenantPrincipal principal;
    private Tenant tenant;
    private UUID tenantId;

    @BeforeEach
    void setUp() {
        tenantId = UUID.randomUUID();
        principal = new TenantPrincipal(tenantId, "acme");

        var quota = new TenantQuotaConfig();
        quota.setRateLimitPerMin(100);
        quota.setMaxConcurrentJobs(10);
        quota.setIdempotencyTtlHours(24);
        quota.setKafkaJobTopic("jobs." + tenantId);
        quota.setKafkaDlqTopic("jobs.dlq." + tenantId);

        var retry = new TenantRetryConfig();
        retry.setMaxAttempts(5);
        retry.setBaseDelayMs(1000L);
        retry.setMaxDelayMs(300000L);
        retry.setBackoffStrategy(BackoffStrategy.EXPONENTIAL);
        retry.setJitterEnabled(true);

        tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setSlug("acme");
        tenant.setQuotaConfig(quota);
        tenant.setRetryConfig(retry);
    }

    // ── submit ──────────────────────────────────────────────────────────────

    @Test
    void submit_savesJobAndOutbox_returnsJobResponse() {
        var request = new SubmitJobRequest("email.send", Map.of("to", "user@example.com"), null);
        doNothing().when(rateLimitService).checkAndIncrement(tenantId);
        when(tenantService.loadTenantWithConfig(tenantId)).thenReturn(tenant);

        Job saved = jobWithDefaults(tenantId);
        when(jobRepository.save(any(Job.class))).thenReturn(saved);

        JobResponse response = jobService.submit(principal, null, request);

        assertThat(response.jobId()).isEqualTo(saved.getId());
        assertThat(response.status()).isEqualTo(JobStatus.PENDING);
        verify(jobOutboxRepository).save(any());
    }

    @Test
    void submit_withIdempotencyKey_returnsExistingJobOnDuplicate() {
        String idemKey = "req-abc-123";
        var request = new SubmitJobRequest("email.send", Map.of("to", "u@x.com"), null);
        doNothing().when(rateLimitService).checkAndIncrement(tenantId);

        Job existing = jobWithDefaults(tenantId);
        when(idempotencyService.resolve(tenantId, idemKey)).thenReturn(Optional.of(existing));
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(existing.getId()))
                .thenReturn(Optional.empty());

        JobResponse response = jobService.submit(principal, idemKey, request);

        assertThat(response.jobId()).isEqualTo(existing.getId());
        verify(jobRepository, never()).save(any());
        verify(jobOutboxRepository, never()).save(any());
    }

    @Test
    void submit_withCustomRetryPolicy_snapshotsOverrides() {
        var retryPolicy = new RetryPolicyRequest(500, 60000, BackoffStrategy.LINEAR, false);
        var opts = new JobOptions(3, null, 4, retryPolicy, null);
        var request = new SubmitJobRequest("report.generate", Map.of(), opts);

        doNothing().when(rateLimitService).checkAndIncrement(tenantId);
        when(tenantService.loadTenantWithConfig(tenantId)).thenReturn(tenant);

        ArgumentCaptor<Job> captor = ArgumentCaptor.forClass(Job.class);
        Job saved = jobWithDefaults(tenantId);
        when(jobRepository.save(captor.capture())).thenReturn(saved);

        jobService.submit(principal, null, request);

        Job captured = captor.getValue();
        assertThat(captured.getBaseDelayMs()).isEqualTo(500L);
        assertThat(captured.getBackoffStrategy()).isEqualTo(BackoffStrategy.LINEAR);
        assertThat(captured.isJitterEnabled()).isFalse();
        assertThat(captured.getMaxAttempts()).isEqualTo((short) 4);
        assertThat(captured.getPriority()).isEqualTo((short) 3);
    }

    // ── getJob ───────────────────────────────────────────────────────────────

    @Test
    void getJob_returnsJobResponse() {
        Job job = jobWithDefaults(tenantId);
        when(jobRepository.findByIdAndTenantId(job.getId(), tenantId)).thenReturn(Optional.of(job));
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(job.getId())).thenReturn(Optional.empty());

        JobResponse response = jobService.getJob(principal, job.getId());

        assertThat(response.jobId()).isEqualTo(job.getId());
    }

    @Test
    void getJob_throwsNotFound_whenJobBelongsToOtherTenant() {
        UUID jobId = UUID.randomUUID();
        when(jobRepository.findByIdAndTenantId(jobId, tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.getJob(principal, jobId))
                .isInstanceOf(JobNotFoundException.class);
    }

    // ── listJobs ─────────────────────────────────────────────────────────────

    @Test
    void listJobs_withoutStatusFilter_returnsPage() {
        List<Job> jobs = List.of(jobWithDefaults(tenantId), jobWithDefaults(tenantId));
        when(jobRepository.findByTenantId(eq(tenantId), any(PageRequest.class)))
                .thenReturn(new SliceImpl<>(jobs));

        PagedResponse<JobResponse> response = jobService.listJobs(principal, null, null, 20);

        assertThat(response.items()).hasSize(2);
        assertThat(response.hasMore()).isFalse();
    }

    @Test
    void listJobs_withStatusFilter_returnsPendingOnly() {
        List<Job> jobs = List.of(jobWithDefaults(tenantId));
        when(jobRepository.findByTenantIdAndStatus(eq(tenantId), eq(JobStatus.PENDING), any()))
                .thenReturn(new SliceImpl<>(jobs));

        PagedResponse<JobResponse> response = jobService.listJobs(principal, "pending", null, 20);

        assertThat(response.items()).hasSize(1);
    }

    @Test
    void listJobs_setsHasMoreAndNextCursor_whenResultsExceedLimit() {
        // Return limit+1 results to simulate more pages
        List<Job> jobs = List.of(
                jobWithDefaults(tenantId), jobWithDefaults(tenantId), jobWithDefaults(tenantId));
        when(jobRepository.findByTenantId(eq(tenantId), any())).thenReturn(new SliceImpl<>(jobs));

        PagedResponse<JobResponse> response = jobService.listJobs(principal, null, null, 2);

        assertThat(response.hasMore()).isTrue();
        assertThat(response.nextCursor()).isNotNull();
        assertThat(response.items()).hasSize(2);
    }

    // ── cancelJob ────────────────────────────────────────────────────────────

    @Test
    void cancelJob_updatesToCancelled_whenPending() {
        Job job = jobWithDefaults(tenantId);
        job.setStatus(JobStatus.PENDING);
        when(jobRepository.findByIdAndTenantId(job.getId(), tenantId)).thenReturn(Optional.of(job));

        jobService.cancelJob(principal, job.getId());

        verify(jobRepository).updateStatus(job.getId(), JobStatus.CANCELLED);
    }

    @Test
    void cancelJob_throws_whenJobIsRunning() {
        Job job = jobWithDefaults(tenantId);
        job.setStatus(JobStatus.RUNNING);
        when(jobRepository.findByIdAndTenantId(job.getId(), tenantId)).thenReturn(Optional.of(job));

        assertThatThrownBy(() -> jobService.cancelJob(principal, job.getId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PENDING");
    }

    @Test
    void cancelJob_throws_whenJobNotFound() {
        UUID jobId = UUID.randomUUID();
        when(jobRepository.findByIdAndTenantId(jobId, tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> jobService.cancelJob(principal, jobId))
                .isInstanceOf(JobNotFoundException.class);
    }

    // ── listRuns ─────────────────────────────────────────────────────────────

    @Test
    void listRuns_throwsNotFound_whenJobNotOwnedByTenant() {
        UUID jobId = UUID.randomUUID();
        when(jobRepository.existsByIdAndTenantId(jobId, tenantId)).thenReturn(false);

        assertThatThrownBy(() -> jobService.listRuns(principal, jobId))
                .isInstanceOf(JobNotFoundException.class);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Job jobWithDefaults(UUID tenantId) {
        Job job = new Job();
        job.setId(UUID.randomUUID());
        job.setTenantId(tenantId);
        job.setJobType("email.send");
        job.setPayload(Map.of());
        job.setStatus(JobStatus.PENDING);
        job.setAttemptsMade((short) 0);
        job.setMaxAttempts((short) 5);
        job.setBaseDelayMs(1000L);
        job.setMaxDelayMs(300000L);
        job.setBackoffStrategy(BackoffStrategy.EXPONENTIAL);
        job.setJitterEnabled(true);
        job.setPriority((short) 5);
        job.setScheduledAt(Instant.now());
        job.setCreatedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        return job;
    }
}
