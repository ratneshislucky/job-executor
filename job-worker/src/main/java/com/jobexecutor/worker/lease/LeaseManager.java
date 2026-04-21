package com.jobexecutor.worker.lease;

import com.jobexecutor.common.redis.RedisKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Redis-backed per-job lease guard.
 *
 * Prevents double-execution when Kafka rebalances mid-flight:
 *   - acquire() — SET NX PX 30000 (atomic, only one worker wins)
 *   - renew()   — Lua: only the owning worker can extend TTL
 *   - release() — Lua: only the owning worker can delete the key
 */
@Component
public class LeaseManager {

    private static final Logger log = LoggerFactory.getLogger(LeaseManager.class);

    private static final long LEASE_TTL_MS = 30_000L;

    private static final String RENEW_LUA = """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                redis.call('PEXPIRE', KEYS[1], ARGV[2])
                return 1
            end
            return 0
            """;

    private static final String RELEASE_LUA = """
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """;

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> renewScript;
    private final DefaultRedisScript<Long> releaseScript;

    public LeaseManager(StringRedisTemplate redisTemplate) {
        this.redisTemplate  = redisTemplate;
        this.renewScript    = new DefaultRedisScript<>(RENEW_LUA, Long.class);
        this.releaseScript  = new DefaultRedisScript<>(RELEASE_LUA, Long.class);
    }

    /**
     * Attempt to acquire an exclusive lease for the given job.
     * Returns true only if this worker won the SET NX race.
     */
    public boolean acquire(UUID jobId, String workerId) {
        String key = RedisKeys.jobLease(jobId);
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(key, workerId, Duration.ofMillis(LEASE_TTL_MS));
        boolean won = Boolean.TRUE.equals(acquired);
        if (!won) {
            log.debug("Lease already held: jobId={} key={}", jobId, key);
        }
        return won;
    }

    /**
     * Renew the lease TTL — only succeeds if this worker still owns it.
     * Returns false if the lease was stolen or expired (worker must abort).
     */
    public boolean renew(UUID jobId, String workerId) {
        String key = RedisKeys.jobLease(jobId);
        Long result = redisTemplate.execute(
                renewScript,
                List.of(key),
                workerId,
                String.valueOf(LEASE_TTL_MS)
        );
        boolean renewed = Long.valueOf(1L).equals(result);
        if (!renewed) {
            log.warn("Lease renewal failed — lease lost or expired: jobId={} workerId={}", jobId, workerId);
        } else {
            log.trace("Lease renewed: jobId={} ttlMs={}", jobId, LEASE_TTL_MS);
        }
        return renewed;
    }

    /**
     * Release the lease — only deletes if still owned by this worker.
     * Safe to call multiple times (idempotent from the owning worker's perspective).
     */
    public void release(UUID jobId, String workerId) {
        String key = RedisKeys.jobLease(jobId);
        Long deleted = redisTemplate.execute(releaseScript, List.of(key), workerId);
        if (Long.valueOf(1L).equals(deleted)) {
            log.debug("Lease released: jobId={} workerId={}", jobId, workerId);
        } else {
            log.debug("Lease release was no-op (already expired or stolen): jobId={}", jobId);
        }
    }
}
