package com.jobexecutor.api.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;

public record ReplayDlqRequest(

        @Min(1) @Max(20)
        Integer maxAttempts,

        Instant scheduledAt
) {}
