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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternalJobCallbackServiceTest {

    @Mock JobRepository      jobRepository;
    @Mock JobRunRepository   jobRunRepository;
    @Mock JobEventRepository jobEventRepository;
    @Mock DlqEntryRepository dlqEntryRepository;
    @Mock JobMetrics         jobMetrics;

    @InjectMocks InternalJobCallbackService service;

    private static final UUID JOB_ID    = UUID.randomUUID();
    private static final UUID TENANT_ID = UUID.randomUUID();

    private Job job;

    @BeforeEach
    void setup() {
        job = new Job();
        job.setId(JOB_ID);
        job.setTenantId(TENANT_ID);
        job.setJobType("email.send");
        when(jobRepository.findById(JOB_ID)).thenReturn(Optional.of(job));
    }

    // ── markRunning ──────────────────────────────────────────────────────────

    @Test
    void markRunning_updatesStatusAndCreatesRunAndEvent() {
        when(jobRepository.markRunningIfEligible(eq(JOB_ID), any(), any())).thenReturn(1);
        when(jobRunRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(jobEventRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.markRunning(JOB_ID, "worker-1", 1);

        verify(jobRepository).markRunningIfEligible(eq(JOB_ID), eq(JobStatus.RUNNING), any());

        var runCaptor = ArgumentCaptor.forClass(JobRun.class);
        verify(jobRunRepository).save(runCaptor.capture());
        JobRun run = runCaptor.getValue();
        assertThat(run.getJobId()).isEqualTo(JOB_ID);
        assertThat(run.getTenantId()).isEqualTo(TENANT_ID);
        assertThat(run.getWorkerId()).isEqualTo("worker-1");
        assertThat(run.getAttemptNumber()).isEqualTo((short) 1);
        assertThat(run.getOutcome()).isEqualTo(RunOutcome.RUNNING);

        var eventCaptor = ArgumentCaptor.forClass(JobEvent.class);
        verify(jobEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo("RUNNING");
        assertThat(eventCaptor.getValue().getActor()).isEqualTo("worker-1");
    }

    @Test
    void markRunning_throws_whenJobNotFound() {
        when(jobRepository.findById(JOB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRunning(JOB_ID, "w", 1))
                .isInstanceOf(JobNotFoundException.class);

        verify(jobRepository, never()).updateStatus(any(), any());
    }

    // ── markCompleted ────────────────────────────────────────────────────────

    @Test
    void markCompleted_updatesStatusAndFinalizesRunAndEvent() {
        JobRun run = new JobRun();
        run.setOutcome(RunOutcome.RUNNING);
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(JOB_ID))
                .thenReturn(Optional.of(run));

        service.markCompleted(JOB_ID, Map.of("messageId", "msg-1"));

        verify(jobRepository).updateStatus(JOB_ID, JobStatus.COMPLETED);
        assertThat(run.getOutcome()).isEqualTo(RunOutcome.SUCCEEDED);
        assertThat(run.getResult()).containsEntry("messageId", "msg-1");
        assertThat(run.getFinishedAt()).isNotNull();

        var eventCaptor = ArgumentCaptor.forClass(JobEvent.class);
        verify(jobEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo("COMPLETED");
    }

    @Test
    void markCompleted_isNoop_whenNoRunExists() {
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(JOB_ID))
                .thenReturn(Optional.empty());

        service.markCompleted(JOB_ID, Map.of());

        verify(jobRepository).updateStatus(JOB_ID, JobStatus.COMPLETED);
        verify(jobRunRepository, never()).save(any());
    }

    // ── scheduleRetry ────────────────────────────────────────────────────────

    @Test
    void scheduleRetry_resetsStatusAndRecordsFailedRun() {
        JobRun run = new JobRun();
        run.setOutcome(RunOutcome.RUNNING);
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(JOB_ID))
                .thenReturn(Optional.of(run));

        service.scheduleRetry(JOB_ID, "connection timeout", 5000L, 2);

        verify(jobRepository).updateStatusAndNextAttemptAt(eq(JOB_ID), eq(JobStatus.PENDING), any());
        assertThat(run.getOutcome()).isEqualTo(RunOutcome.FAILED);
        assertThat(run.getErrorMessage()).isEqualTo("connection timeout");

        var eventCaptor = ArgumentCaptor.forClass(JobEvent.class);
        verify(jobEventRepository).save(eventCaptor.capture());
        JobEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo("RETRY_SCHEDULED");
        assertThat(event.getDetail()).containsEntry("delayMs", 5000L);
        assertThat(event.getDetail()).containsEntry("attemptNumber", 2);
    }

    // ── markDead ─────────────────────────────────────────────────────────────

    @Test
    void markDead_updatesStatusAndRecordsDeadEvent() {
        JobRun run = new JobRun();
        run.setOutcome(RunOutcome.RUNNING);
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(JOB_ID))
                .thenReturn(Optional.of(run));

        service.markDead(JOB_ID, "all retries exhausted");

        verify(jobRepository).updateStatus(JOB_ID, JobStatus.DEAD);
        assertThat(run.getOutcome()).isEqualTo(RunOutcome.FAILED);
        assertThat(run.getErrorMessage()).isEqualTo("all retries exhausted");

        var dlqCaptor = ArgumentCaptor.forClass(DlqEntry.class);
        verify(dlqEntryRepository).save(dlqCaptor.capture());
        assertThat(dlqCaptor.getValue().getJobId()).isEqualTo(JOB_ID);
        assertThat(dlqCaptor.getValue().getTenantId()).isEqualTo(TENANT_ID);
        assertThat(dlqCaptor.getValue().getFinalError()).isEqualTo("all retries exhausted");

        var eventCaptor = ArgumentCaptor.forClass(JobEvent.class);
        verify(jobEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo("DEAD");
    }

    @Test
    void markDead_withNullError_doesNotPutErrorInDetail() {
        when(jobRunRepository.findFirstByJobIdOrderByAttemptNumberDesc(JOB_ID))
                .thenReturn(Optional.empty());

        service.markDead(JOB_ID, null);

        verify(jobRepository).updateStatus(JOB_ID, JobStatus.DEAD);
        verify(dlqEntryRepository).save(any(DlqEntry.class));

        var eventCaptor = ArgumentCaptor.forClass(JobEvent.class);
        verify(jobEventRepository).save(eventCaptor.capture());
        // null error → empty map → stored as null detail
        assertThat(eventCaptor.getValue().getDetail()).isNull();
    }
}
