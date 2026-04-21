package com.jobexecutor.worker.retry;

import com.jobexecutor.common.kafka.JobMessage;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyEvaluatorTest {

    private final RetryPolicyEvaluator evaluator = new RetryPolicyEvaluator();

    // ── shouldRetry ──────────────────────────────────────────────────────────

    @Test
    void shouldRetry_returnsFalse_whenAttemptsExhausted() {
        JobMessage msg = message(5, 5, BackoffStrategy.EXPONENTIAL, 1000L, 300000L, false);
        assertThat(evaluator.shouldRetry(msg)).isFalse();
    }

    @Test
    void shouldRetry_returnsTrue_whenAttemptsRemain() {
        JobMessage msg = message(2, 5, BackoffStrategy.EXPONENTIAL, 1000L, 300000L, false);
        assertThat(evaluator.shouldRetry(msg)).isTrue();
    }

    // ── exponential backoff ──────────────────────────────────────────────────

    @ParameterizedTest(name = "attempt={0} expected>={1}ms")
    @CsvSource({
            "1, 1000",   // 1000 * 2^0 = 1000
            "2, 2000",   // 1000 * 2^1 = 2000
            "3, 4000",   // 1000 * 2^2 = 4000
    })
    void exponential_delayGrowsCorrectly(int attempt, long minExpected) {
        JobMessage msg = message(attempt, 10, BackoffStrategy.EXPONENTIAL, 1000L, 600000L, false);
        long delay = evaluator.nextDelayMs(msg);
        assertThat(delay).isGreaterThanOrEqualTo(minExpected);
    }

    @Test
    void exponential_respectsMaxDelay() {
        // attempt 10 would be 512000ms but capped at 10000ms
        JobMessage msg = message(10, 20, BackoffStrategy.EXPONENTIAL, 1000L, 10000L, false);
        assertThat(evaluator.nextDelayMs(msg)).isEqualTo(10000L);
    }

    // ── linear backoff ───────────────────────────────────────────────────────

    @ParameterizedTest(name = "attempt={0} expectedDelay={1}ms")
    @CsvSource({
            "1, 500",
            "2, 1000",
            "3, 1500",
    })
    void linear_delayGrowsLinearly(int attempt, long expected) {
        JobMessage msg = message(attempt, 10, BackoffStrategy.LINEAR, 500L, 300000L, false);
        assertThat(evaluator.nextDelayMs(msg)).isEqualTo(expected);
    }

    // ── fixed backoff ────────────────────────────────────────────────────────

    @Test
    void fixed_delayIsConstant() {
        for (int attempt = 1; attempt <= 4; attempt++) {
            JobMessage msg = message(attempt, 5, BackoffStrategy.FIXED, 2000L, 300000L, false);
            assertThat(evaluator.nextDelayMs(msg)).isEqualTo(2000L);
        }
    }

    // ── jitter ───────────────────────────────────────────────────────────────

    @Test
    void jitter_addsUpTo25Percent() {
        long base = 1000L;
        for (int i = 0; i < 50; i++) {
            JobMessage msg = message(1, 5, BackoffStrategy.FIXED, base, 300000L, true);
            long delay = evaluator.nextDelayMs(msg);
            assertThat(delay).isBetween(base, (long) (base * 1.25) + 1);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private JobMessage message(int attempt, int maxAttempts, BackoffStrategy strategy,
                               long baseDelayMs, long maxDelayMs, boolean jitter) {
        return new JobMessage(
                1,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "test.job",
                Map.of(),
                (short) 5,
                attempt,
                maxAttempts,
                baseDelayMs,
                maxDelayMs,
                strategy,
                jitter,
                Instant.now(),
                null,
                Instant.now()
        );
    }
}
