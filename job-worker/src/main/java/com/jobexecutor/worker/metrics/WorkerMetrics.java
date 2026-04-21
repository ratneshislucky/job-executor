package com.jobexecutor.worker.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class WorkerMetrics {

    private final MeterRegistry registry;

    public WorkerMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordExecution(String jobType, String outcome, long durationMs) {
        Timer.builder("worker_job_duration_seconds")
                .tag("job_type", safe(jobType))
                .tag("outcome", outcome)
                .description("Worker job handler execution duration")
                .publishPercentileHistogram(true)
                .register(registry)
                .record(Duration.ofMillis(durationMs));

        registry.counter("worker_job_executions_total",
                "job_type", safe(jobType), "outcome", outcome).increment();
    }

    public void recordLeaseSkipped() {
        registry.counter("worker_lease_skipped_total").increment();
    }

    public void recordTerminalStateSkipped() {
        registry.counter("worker_terminal_state_skipped_total").increment();
    }

    public void recordDlqSent(String jobType) {
        registry.counter("worker_dlq_sent_total", "job_type", safe(jobType)).increment();
    }

    private String safe(String value) {
        return value != null ? value : "unknown";
    }
}
