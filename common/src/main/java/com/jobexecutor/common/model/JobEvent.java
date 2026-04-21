package com.jobexecutor.common.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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
 * Append-only audit log of job state transitions.
 * Written by InternalJobCallbackService on every state change.
 */
@Entity
@Table(name = "job_events")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class JobEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(nullable = false)
    UUID jobId;

    @Column(nullable = false)
    UUID tenantId;

    @Column(nullable = false, length = 64)
    String eventType;

    String actor;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, Object> detail;

    @Column(nullable = false, updatable = false)
    Instant occurredAt;

    @jakarta.persistence.PrePersist
    protected void onCreate() {
        occurredAt = Instant.now();
    }
}
