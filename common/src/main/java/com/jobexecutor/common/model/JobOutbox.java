package com.jobexecutor.common.model;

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
 * Transactional Outbox table.
 * Written atomically with the jobs INSERT. The outbox poller
 * reads unpublished rows and produces them to Kafka.
 */
@Entity
@Table(name = "job_outbox")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class JobOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false)
    UUID jobId;

    @Column(nullable = false)
    UUID tenantId;

    @Column(nullable = false)
    String kafkaTopic;

    @Column(nullable = false)
    String kafkaKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    Map<String, Object> payload;

    Instant publishedAt;   // null = pending publish

    @Column(nullable = false)
    int failCount = 0;

    String lastError;

    @Column(nullable = false, updatable = false)
    Instant createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }
}
