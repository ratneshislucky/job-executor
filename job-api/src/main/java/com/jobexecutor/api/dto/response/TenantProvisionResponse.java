package com.jobexecutor.api.dto.response;

import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.enums.BackoffStrategy;

import java.time.Instant;
import java.util.UUID;

public record TenantProvisionResponse(
        UUID tenantId,
        String name,
        String slug,
        String kafkaJobTopic,
        String kafkaDlqTopic,
        QuotaConfig quota,
        RetryConfig retry,
        Instant createdAt
) {
    public record QuotaConfig(int rateLimitPerMin, int maxConcurrentJobs, int idempotencyTtlHours) {}
    public record RetryConfig(int maxAttempts, long baseDelayMs, long maxDelayMs,
                              BackoffStrategy backoffStrategy, boolean jitterEnabled) {}

    public static TenantProvisionResponse from(Tenant tenant) {
        var q = tenant.getQuotaConfig();
        var r = tenant.getRetryConfig();
        return new TenantProvisionResponse(
                tenant.getId(),
                tenant.getName(),
                tenant.getSlug(),
                q.getKafkaJobTopic(),
                q.getKafkaDlqTopic(),
                new QuotaConfig(q.getRateLimitPerMin(), q.getMaxConcurrentJobs(), q.getIdempotencyTtlHours()),
                new RetryConfig(r.getMaxAttempts(), r.getBaseDelayMs(), r.getMaxDelayMs(),
                        r.getBackoffStrategy(), r.isJitterEnabled()),
                tenant.getCreatedAt()
        );
    }
}
