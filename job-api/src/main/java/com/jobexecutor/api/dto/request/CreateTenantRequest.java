package com.jobexecutor.api.dto.request;

import com.jobexecutor.common.model.enums.BackoffStrategy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(

        @NotBlank @Size(max = 255)
        String name,

        @NotBlank
        @Size(max = 100)
        @Pattern(regexp = "^[a-z0-9-]+$", message = "slug must be lowercase alphanumeric with hyphens")
        String slug,

        @Valid
        QuotaConfigRequest quota,

        @Valid
        RetryConfigRequest retry
) {
    public record QuotaConfigRequest(
            Integer rateLimitPerMin,
            Integer maxConcurrentJobs,
            Integer idempotencyTtlHours
    ) {}

    public record RetryConfigRequest(
            Integer maxAttempts,
            Long baseDelayMs,
            Long maxDelayMs,
            BackoffStrategy backoffStrategy,
            Boolean jitterEnabled
    ) {}
}
