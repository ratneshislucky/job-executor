package com.jobexecutor.api.dto.request;

import com.jobexecutor.common.model.enums.BackoffStrategy;
import jakarta.validation.constraints.Positive;

public record RetryPolicyRequest(

        @Positive
        Integer baseDelayMs,

        @Positive
        Integer maxDelayMs,

        BackoffStrategy backoffStrategy,

        Boolean jitterEnabled
) {}
