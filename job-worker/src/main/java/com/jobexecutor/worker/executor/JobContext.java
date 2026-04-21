package com.jobexecutor.worker.executor;

import java.util.Map;
import java.util.UUID;

public record JobContext(
        UUID jobId,
        UUID tenantId,
        String jobType,
        Map<String, Object> payload,
        int attemptNumber,
        int maxAttempts
) {}
