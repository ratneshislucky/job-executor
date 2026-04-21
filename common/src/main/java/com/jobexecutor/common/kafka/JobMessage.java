package com.jobexecutor.common.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jobexecutor.common.model.enums.BackoffStrategy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Canonical message schema produced to jobs.{tenantId} Kafka topic.
 * jobId and tenantId are UUIDs. backoffStrategy is an enum — never a raw String.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JobMessage(
        int schemaVersion,
        UUID jobId,
        UUID tenantId,
        String jobType,
        Map<String, Object> payload,
        short priority,
        int attemptNumber,
        int maxAttempts,
        long baseDelayMs,
        long maxDelayMs,
        BackoffStrategy backoffStrategy,
        boolean jitterEnabled,
        Instant scheduledAt,
        Map<String, String> traceContext,
        Instant producedAt
) {
    public static JobMessage of(
            UUID jobId, UUID tenantId, String jobType,
            Map<String, Object> payload, short priority,
            int attemptNumber, int maxAttempts,
            long baseDelayMs, long maxDelayMs,
            BackoffStrategy backoffStrategy, boolean jitterEnabled,
            Instant scheduledAt, Map<String, String> traceContext) {
        return new JobMessage(
                1, jobId, tenantId, jobType, payload, priority,
                attemptNumber, maxAttempts, baseDelayMs, maxDelayMs,
                backoffStrategy, jitterEnabled, scheduledAt,
                traceContext, Instant.now());
    }
}
