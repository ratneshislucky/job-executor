package com.jobexecutor.worker.retry;

import com.jobexecutor.common.kafka.JobMessage;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

@Component
public class RetryPolicyEvaluator {

    private static final Logger log = LoggerFactory.getLogger(RetryPolicyEvaluator.class);

    /**
     * Returns the delay in milliseconds before the next attempt,
     * or -1 if the job has exhausted all attempts and should go to DLQ.
     */
    public long nextDelayMs(JobMessage message) {
        int attemptsMade = message.attemptNumber();
        if (attemptsMade >= message.maxAttempts()) {
            log.debug("Job {} exhausted all {} attempts — no retry", message.jobId(), message.maxAttempts());
            return -1;
        }

        long delay = computeBaseDelay(message.backoffStrategy(), message.baseDelayMs(),
                message.maxDelayMs(), attemptsMade);

        if (message.jitterEnabled()) {
            long jitter = (long) (delay * 0.25 * ThreadLocalRandom.current().nextDouble());
            delay += jitter;
            log.debug("Job {} attempt={} strategy={} baseDelay={}ms jitter={}ms finalDelay={}ms",
                    message.jobId(), attemptsMade, message.backoffStrategy(), delay - jitter, jitter, delay);
        } else {
            log.debug("Job {} attempt={} strategy={} delay={}ms",
                    message.jobId(), attemptsMade, message.backoffStrategy(), delay);
        }

        return delay;
    }

    public boolean shouldRetry(JobMessage message) {
        return nextDelayMs(message) >= 0;
    }

    private long computeBaseDelay(BackoffStrategy strategy, long baseDelayMs, long maxDelayMs, int attemptsMade) {
        return switch (strategy) {
            case EXPONENTIAL -> Math.min(baseDelayMs * (1L << (attemptsMade - 1)), maxDelayMs);
            case LINEAR      -> Math.min(baseDelayMs * attemptsMade, maxDelayMs);
            case FIXED       -> baseDelayMs;
        };
    }
}
