package com.jobexecutor.api.metrics;

import com.jobexecutor.api.repository.DlqEntryRepository;
import com.jobexecutor.api.repository.JobRepository;
import com.jobexecutor.common.model.enums.DlqStatus;
import com.jobexecutor.common.model.enums.JobStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class JobMetrics {

    private final MeterRegistry registry;

    public JobMetrics(MeterRegistry registry,
                      JobRepository jobRepository,
                      DlqEntryRepository dlqRepository) {
        this.registry = registry;

        Gauge.builder("jobs_submitted_total", jobRepository,
                        r -> (double) r.count())
                .description("Total jobs ever submitted (all time)")
                .register(registry);

        Gauge.builder("jobs_pending", jobRepository,
                        r -> (double) r.countByStatus(JobStatus.PENDING))
                .description("Jobs currently in PENDING state")
                .register(registry);

        Gauge.builder("jobs_running", jobRepository,
                        r -> (double) r.countByStatus(JobStatus.RUNNING))
                .description("Jobs currently in RUNNING state")
                .register(registry);

        Gauge.builder("jobs_completed_total", jobRepository,
                        r -> (double) r.countByStatus(JobStatus.COMPLETED))
                .description("Total jobs completed (all time)")
                .register(registry);

        Gauge.builder("jobs_dead_total", jobRepository,
                        r -> (double) r.countByStatus(JobStatus.DEAD))
                .description("Total jobs dead (all time)")
                .register(registry);

        Gauge.builder("jobs_dlq_pending_review", dlqRepository,
                        r -> (double) r.countByDlqStatus(DlqStatus.PENDING_REVIEW))
                .description("DLQ entries awaiting review")
                .register(registry);
    }

    public void recordSubmitted(String jobType) {
    }

    public void recordCompleted(String jobType, Instant submittedAt) {
        if (submittedAt != null) {
            Timer.builder("jobs_e2e_duration_seconds")
                    .tag("job_type", safe(jobType))
                    .description("End-to-end duration from submission to completion")
                    .register(registry)
                    .record(Duration.between(submittedAt, Instant.now()));
        }
    }

    public void recordRetried(String jobType) {
        counter("jobs_retried_total", "job_type", safe(jobType)).increment();
    }

    public void recordDead(String jobType) {
    }

    private Counter counter(String name, String... tags) {
        return registry.counter(name, tags);
    }

    private String safe(String value) {
        return value != null ? value : "unknown";
    }
}
