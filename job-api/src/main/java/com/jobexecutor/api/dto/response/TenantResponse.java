package com.jobexecutor.api.dto.response;

import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;

import java.time.Instant;
import java.util.UUID;

public record TenantResponse(
        UUID tenantId,
        String name,
        String slug,
        QuotaConfig quota,
        RetryConfig retry,
        Instant createdAt
) {
    public record QuotaConfig(
            int rateLimitPerMin,
            int maxConcurrentJobs,
            int idempotencyTtlHours,
            String kafkaJobTopic,
            String kafkaDlqTopic
    ) {}

    public record RetryConfig(
            int maxAttempts,
            long baseDelayMs,
            long maxDelayMs,
            BackoffStrategy backoffStrategy,
            boolean jitterEnabled
    ) {}

    public static TenantResponse from(Tenant tenant) {
        TenantQuotaConfig q = tenant.getQuotaConfig();
        TenantRetryConfig r = tenant.getRetryConfig();
        return new TenantResponse(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                new QuotaConfig(q.getRateLimitPerMin(), q.getMaxConcurrentJobs(),
                        q.getIdempotencyTtlHours(), q.getKafkaJobTopic(), q.getKafkaDlqTopic()),
                new RetryConfig(r.getMaxAttempts(), r.getBaseDelayMs(), r.getMaxDelayMs(),
                        r.getBackoffStrategy(), r.isJitterEnabled()),
                tenant.getCreatedAt()
        );
    }
}
