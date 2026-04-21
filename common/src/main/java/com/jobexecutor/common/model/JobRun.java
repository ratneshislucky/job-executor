package com.jobexecutor.common.model;

import com.jobexecutor.common.model.enums.RunOutcome;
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
 * Represents a single execution attempt for a job.
 * One row is created per attempt; never mutated in bulk — only finalized once.
 */
@Entity
@Table(name = "job_runs")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class JobRun {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(nullable = false)
    UUID jobId;

    @Column(nullable = false)
    UUID tenantId;

    @Column(nullable = false)
    short attemptNumber;

    String workerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    RunOutcome outcome = RunOutcome.RUNNING;

    @Column(nullable = false)
    Instant startedAt;

    Instant finishedAt;

    Integer durationMs;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, Object> result;

    String errorMessage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, Object> errorDetail;

    Instant leaseExpiresAt;

    @Column(nullable = false, updatable = false)
    Instant createdAt;

    @PrePersist
    protected void onCreate() {
        startedAt = Instant.now();
        createdAt = Instant.now();
    }
}
