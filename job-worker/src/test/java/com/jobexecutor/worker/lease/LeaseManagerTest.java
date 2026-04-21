package com.jobexecutor.worker.lease;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LeaseManagerTest {

    @Mock StringRedisTemplate redisTemplate;
    @Mock ValueOperations<String, String> valueOps;

    @InjectMocks LeaseManager leaseManager;

    private final UUID jobId   = UUID.randomUUID();
    private final String workerId = "worker-1";

    @Test
    void acquire_returnsTrue_whenRedisSetNxSucceeds() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq(workerId), any(Duration.class))).thenReturn(true);

        assertThat(leaseManager.acquire(jobId, workerId)).isTrue();
    }

    @Test
    void acquire_returnsFalse_whenLeaseAlreadyHeld() {
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq(workerId), any(Duration.class))).thenReturn(false);

        assertThat(leaseManager.acquire(jobId, workerId)).isFalse();
    }

    @Test
    void renew_returnsTrue_whenLuaReturns1() {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(), any()))
                .thenReturn(1L);

        assertThat(leaseManager.renew(jobId, workerId)).isTrue();
    }

    @Test
    void renew_returnsFalse_whenLeaseStolen() {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any(), any()))
                .thenReturn(0L);

        assertThat(leaseManager.renew(jobId, workerId)).isFalse();
    }

    @Test
    void release_callsLuaScript() {
        when(redisTemplate.execute(any(DefaultRedisScript.class), anyList(), any()))
                .thenReturn(1L);

        leaseManager.release(jobId, workerId);

        verify(redisTemplate).execute(any(DefaultRedisScript.class), anyList(), any());
    }
}
