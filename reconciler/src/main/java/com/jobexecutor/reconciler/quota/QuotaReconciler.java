package com.jobexecutor.reconciler.quota;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Reconciles the Redis concurrency counter against Postgres ground truth every 60 seconds.
 * Handles counter drift caused by crashed workers that never decremented INCR.
 */
@Component
public class QuotaReconciler {

    private static final Logger log = LoggerFactory.getLogger(QuotaReconciler.class);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    public QuotaReconciler(JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.redis = redis;
    }

    @Scheduled(fixedDelayString = "${reconciler.quota-reconcile-ms:60000}")
    public void reconcile() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT tenant_id, COUNT(*) AS running_count
                FROM jobs
                WHERE status = 'RUNNING'
                GROUP BY tenant_id
                """);

        for (var row : rows) {
            String tenantId = row.get("tenant_id").toString();
            long actual = ((Number) row.get("running_count")).longValue();
            String key = "quota:" + tenantId + ":concurrency";

            String cached = redis.opsForValue().get(key);
            long cachedVal = cached != null ? Long.parseLong(cached) : 0;

            if (cachedVal != actual) {
                log.warn("Quota drift tenantId={} redis={} postgres={} — correcting", tenantId, cachedVal, actual);
                redis.opsForValue().set(key, String.valueOf(actual));
            }
        }
    }
}
