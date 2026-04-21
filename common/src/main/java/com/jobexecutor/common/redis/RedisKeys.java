package com.jobexecutor.common.redis;

import java.util.UUID;

public final class RedisKeys {

    private RedisKeys() {}

    public static String jobLease(UUID jobId) {
        return "job:lease:" + jobId;
    }

    public static String rateLimitCounter(UUID tenantId, long windowEpochMinute) {
        return "rl:" + tenantId + ":" + windowEpochMinute;
    }

    public static String concurrencyQuota(UUID tenantId) {
        return "quota:" + tenantId + ":concurrency";
    }

    public static String idempotencyKey(UUID tenantId, String key) {
        return "idem:" + tenantId + ":" + key;
    }

    public static String tenantConfig(UUID tenantId) {
        return "tenant_cfg:" + tenantId;
    }

    public static String outboxLeader() {
        return "outbox:leader";
    }
}
