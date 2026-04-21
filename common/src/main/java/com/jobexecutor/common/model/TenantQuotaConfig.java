package com.jobexecutor.common.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.FieldDefaults;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_quota_config")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TenantQuotaConfig {

    @Id
    UUID tenantId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "tenant_id")
    Tenant tenant;

    @Column(nullable = false)
    int rateLimitPerMin = 100;

    @Column(nullable = false)
    int maxConcurrentJobs = 10;

    @Column(nullable = false)
    int idempotencyTtlHours = 24;

    @Column(nullable = false)
    String kafkaJobTopic;

    @Column(nullable = false)
    String kafkaDlqTopic;

    @Column(nullable = false)
    Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
