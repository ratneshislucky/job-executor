package com.jobexecutor.api.service;

import com.jobexecutor.api.repository.JobRepository;
import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.redis.RedisKeys;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {

    private final StringRedisTemplate redisTemplate;
    private final JobRepository jobRepository;

    public IdempotencyService(StringRedisTemplate redisTemplate, JobRepository jobRepository) {
        this.redisTemplate = redisTemplate;
        this.jobRepository = jobRepository;
    }

    /**
     * Returns an existing job if the idempotency key was already used.
     * Checks Redis first (fast path), then Postgres (fallback after eviction).
     */
    public Optional<Job> resolve(UUID tenantId, String idempotencyKey) {
        String redisKey = RedisKeys.idempotencyKey(tenantId, idempotencyKey);
        String cachedJobId = redisTemplate.opsForValue().get(redisKey);

        if (cachedJobId != null) {
            return jobRepository.findById(UUID.fromString(cachedJobId));
        }

        return jobRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
    }

    /**
     * Stores the mapping in Redis with a TTL matching the tenant's configured window.
     */
    public void store(UUID tenantId, String idempotencyKey, UUID jobId, int ttlHours) {
        String redisKey = RedisKeys.idempotencyKey(tenantId, idempotencyKey);
        redisTemplate.opsForValue().set(redisKey, jobId.toString(), Duration.ofHours(ttlHours));
    }
}
