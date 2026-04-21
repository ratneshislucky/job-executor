package com.jobexecutor.common.model;

import com.jobexecutor.common.model.enums.DlqStatus;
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

@Entity
@Table(name = "dlq_entries")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DlqEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false, unique = true)
    UUID jobId;

    @Column(nullable = false)
    UUID tenantId;

    @Column(nullable = false)
    String jobType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    Map<String, Object> payload;

    @Column(nullable = false)
    int totalAttempts;

    String finalError;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    Map<String, Object> errorDetail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    DlqStatus dlqStatus = DlqStatus.PENDING_REVIEW;

    Instant replayedAt;
    String replayedBy;
    UUID newJobId;

    Instant discardedAt;
    String discardedBy;
    String discardReason;

    @Column(nullable = false, updatable = false)
    Instant createdAt;

    @Column(nullable = false)
    Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
