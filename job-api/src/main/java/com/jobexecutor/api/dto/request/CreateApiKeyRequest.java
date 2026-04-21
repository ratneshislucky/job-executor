package com.jobexecutor.api.dto.request;

import jakarta.validation.constraints.Size;

import java.time.Instant;

public record CreateApiKeyRequest(

        @Size(max = 255)
        String description,

        Instant expiresAt
) {}
