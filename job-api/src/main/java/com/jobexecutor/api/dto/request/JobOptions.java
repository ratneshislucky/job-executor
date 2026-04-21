package com.jobexecutor.api.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.Map;

public record JobOptions(

        @Min(1) @Max(10)
        Integer priority,

        Instant scheduledAt,

        @Min(1) @Max(20)
        Integer maxAttempts,

        RetryPolicyRequest retryPolicy,

        Map<String, String> metadata
) {}
