package com.jobexecutor.api.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jobexecutor.common.model.ApiKey;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiKeyResponse(
        UUID keyId,
        String keyPrefix,
        String description,
        boolean isActive,
        Instant lastUsedAt,
        Instant expiresAt,
        Instant createdAt,
        String rawKey          // only populated on creation, null on list/get
) {
    public static ApiKeyResponse from(ApiKey key) {
        return new ApiKeyResponse(
                key.getId(),
                key.getKeyPrefix(),
                key.getDescription(),
                key.isActive(),
                key.getLastUsedAt(),
                key.getExpiresAt(),
                key.getCreatedAt(),
                null
        );
    }

    public static ApiKeyResponse fromWithRawKey(ApiKey key, String rawKey) {
        return new ApiKeyResponse(
                key.getId(),
                key.getKeyPrefix(),
                key.getDescription(),
                key.isActive(),
                key.getLastUsedAt(),
                key.getExpiresAt(),
                key.getCreatedAt(),
                rawKey
        );
    }
}
