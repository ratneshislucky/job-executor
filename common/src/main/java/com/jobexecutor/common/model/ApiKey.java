package com.jobexecutor.common.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.FieldDefaults;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "api_keys")
@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public class ApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    Tenant tenant;

    @Column(nullable = false, unique = true)
    String keyHash;

    @Column(nullable = false, length = 12)
    String keyPrefix;

    String description;

    @Column(nullable = false)
    boolean isActive = true;

    Instant expiresAt;

    Instant lastUsedAt;

    @Column(nullable = false, updatable = false)
    Instant createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }
}
