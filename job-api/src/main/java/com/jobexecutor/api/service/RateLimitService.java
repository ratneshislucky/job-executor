package com.jobexecutor.api.service;

import com.jobexecutor.common.redis.RedisKeys;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class RateLimitService {

    private static final String SLIDING_WINDOW_LUA = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            local clearBefore = now - window
            redis.call('ZREMRANGEBYSCORE', key, '-inf', clearBefore)
            local count = redis.call('ZCARD', key)
            if count >= limit then
                return 0
            end
            redis.call('ZADD', key, now, now .. '-' .. math.random(1000000))
            redis.call('PEXPIRE', key, window)
            return 1
            """;

    private static final long WINDOW_MS = 60_000L;

    private final StringRedisTemplate redisTemplate;
    private final TenantService tenantService;
    private final DefaultRedisScript<Long> slidingWindowScript;

    public RateLimitService(StringRedisTemplate redisTemplate, TenantService tenantService) {
        this.redisTemplate = redisTemplate;
        this.tenantService = tenantService;
        this.slidingWindowScript = new DefaultRedisScript<>(SLIDING_WINDOW_LUA, Long.class);
    }

    public void checkAndIncrement(UUID tenantId) {
        long limit = tenantService.loadTenantWithConfig(tenantId)
                .getQuotaConfig().getRateLimitPerMin();
        long now = System.currentTimeMillis();
        long window = now / WINDOW_MS;
        String key = RedisKeys.rateLimitCounter(tenantId, window);

        Long result = redisTemplate.execute(
                slidingWindowScript,
                List.of(key),
                String.valueOf(now),
                String.valueOf(WINDOW_MS),
                String.valueOf(limit)
        );

        if (result == null || result == 0L) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded");
        }
    }
}
