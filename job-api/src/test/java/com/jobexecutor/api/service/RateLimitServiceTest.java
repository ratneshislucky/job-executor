package com.jobexecutor.api.service;

import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RateLimitServiceTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock TenantService tenantService;

    @InjectMocks RateLimitService rateLimitService;

    @Test
    void checkAndIncrement_throws429_whenLuaReturnsZero() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = tenantWithRateLimit(tenantId, 10);
        when(tenantService.loadTenantWithConfig(tenantId)).thenReturn(tenant);
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(0L);

        assertThatThrownBy(() -> rateLimitService.checkAndIncrement(tenantId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Rate limit");
    }

    @Test
    void checkAndIncrement_passes_whenLuaReturnsOne() {
        UUID tenantId = UUID.randomUUID();
        Tenant tenant = tenantWithRateLimit(tenantId, 100);
        when(tenantService.loadTenantWithConfig(tenantId)).thenReturn(tenant);
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(1L);

        // Should not throw
        rateLimitService.checkAndIncrement(tenantId);
    }

    private Tenant tenantWithRateLimit(UUID id, int rateLimit) {
        var quota = new TenantQuotaConfig();
        quota.setRateLimitPerMin(rateLimit);
        quota.setKafkaJobTopic("jobs." + id);
        quota.setKafkaDlqTopic("jobs.dlq." + id);
        quota.setIdempotencyTtlHours(24);
        quota.setMaxConcurrentJobs(10);

        var retry = new TenantRetryConfig();
        retry.setMaxAttempts(5);
        retry.setBaseDelayMs(1000L);
        retry.setMaxDelayMs(300000L);
        retry.setBackoffStrategy(BackoffStrategy.EXPONENTIAL);
        retry.setJitterEnabled(true);

        var tenant = new Tenant();
        tenant.setId(id);
        tenant.setQuotaConfig(quota);
        tenant.setRetryConfig(retry);
        return tenant;
    }
}
