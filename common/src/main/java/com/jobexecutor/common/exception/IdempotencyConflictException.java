package com.jobexecutor.common.exception;

import java.util.UUID;

public class IdempotencyConflictException extends RuntimeException {
    private final UUID existingJobId;

    public IdempotencyConflictException(String idempotencyKey, UUID existingJobId) {
        super("Idempotency key '" + idempotencyKey + "' was used with a different payload.");
        this.existingJobId = existingJobId;
    }

    public UUID getExistingJobId() { return existingJobId; }
}
