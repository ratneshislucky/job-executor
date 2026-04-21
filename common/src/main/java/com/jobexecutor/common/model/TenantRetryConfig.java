package com.jobexecutor.common.model;

import com.jobexecutor.common.model.enums.BackoffStrategy;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.FieldDefaults;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_retry_config")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TenantRetryConfig {

    @Id
    UUID tenantId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "tenant_id")
    Tenant tenant;

    @Column(nullable = false)
    int maxAttempts = 5;

    @Column(nullable = false)
    long baseDelayMs = 1000L;

    @Column(nullable = false)
    long maxDelayMs = 300000L;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    BackoffStrategy backoffStrategy = BackoffStrategy.EXPONENTIAL;

    @Column(nullable = false)
    boolean jitterEnabled = true;

    @Column(nullable = false)
    Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
