package com.jobexecutor.common.model;

import com.jobexecutor.common.model.enums.BackoffStrategy;
import com.jobexecutor.common.model.enums.JobStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.FieldDefaults;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Represents the definition and overall lifecycle state of a job.
 * Per-attempt execution details are stored in {@link JobRun}.
 * Partitioned by created_at (monthly) in Postgres.
 */
@Entity
@Table(name = "jobs")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class Job {

    @Id
    UUID id;

    @Column(nullable = false)
    UUID tenantId;

    String idempotencyKey;

    @Column(nullable = false)
    String jobType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    Map<String, Object> payload;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, String> metadata;

    @Column(nullable = false)
    Instant scheduledAt;

    @Column(nullable = false)
    short priority = 5;

    // Retry config snapshot (copied from TenantRetryConfig at submission time)
    @Column(nullable = false)
    short maxAttempts;

    @Column(nullable = false)
    long baseDelayMs;

    @Column(nullable = false)
    long maxDelayMs;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    BackoffStrategy backoffStrategy;

    @Column(nullable = false)
    boolean jitterEnabled;

    // State machine
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    JobStatus status = JobStatus.PENDING;

    @Column(nullable = false)
    short attemptsMade = 0;

    Instant nextAttemptAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, String> traceContext;

    @Column(nullable = false, updatable = false)
    Instant createdAt;

    @Column(nullable = false)
    Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (scheduledAt == null) scheduledAt = Instant.now();
        createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
