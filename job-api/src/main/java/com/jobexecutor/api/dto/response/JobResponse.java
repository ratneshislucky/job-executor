package com.jobexecutor.api.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.model.JobRun;
import com.jobexecutor.common.model.enums.JobStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record JobResponse(
        UUID jobId,
        UUID tenantId,
        String type,
        JobStatus status,
        short priority,
        Instant scheduledAt,
        short attemptsMade,
        short maxAttempts,
        Instant nextAttemptAt,
        Map<String, Object> payload,
        Map<String, String> metadata,
        Instant createdAt,
        Instant updatedAt,
        JobRunSummary latestRun
) {
    public static JobResponse from(Job job, JobRun latestRun) {
        return new JobResponse(
                job.getId(),
                job.getTenantId(),
                job.getJobType(),
                job.getStatus(),
                job.getPriority(),
                job.getScheduledAt(),
                job.getAttemptsMade(),
                job.getMaxAttempts(),
                job.getNextAttemptAt(),
                job.getPayload(),
                job.getMetadata(),
                job.getCreatedAt(),
                job.getUpdatedAt(),
                latestRun != null ? JobRunSummary.from(latestRun) : null
        );
    }

    public record JobRunSummary(
            UUID runId,
            short attemptNumber,
            String workerId,
            String outcome,
            Instant startedAt,
            Instant finishedAt,
            Integer durationMs,
            Map<String, Object> result,
            String errorMessage
    ) {
        public static JobRunSummary from(JobRun run) {
            return new JobRunSummary(
                    run.getId(),
                    run.getAttemptNumber(),
                    run.getWorkerId(),
                    run.getOutcome().name().toLowerCase(),
                    run.getStartedAt(),
                    run.getFinishedAt(),
                    run.getDurationMs(),
                    run.getResult(),
                    run.getErrorMessage()
            );
        }
    }
}
