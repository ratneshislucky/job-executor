package com.jobexecutor.api.dto.response;

import com.jobexecutor.common.model.DlqEntry;
import com.jobexecutor.common.model.enums.DlqStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record DlqEntryResponse(
        UUID jobId,
        UUID tenantId,
        String jobType,
        Object payload,
        int totalAttempts,
        String finalError,
        DlqStatus dlqStatus,
        Instant createdAt,
        Instant updatedAt
) {
    public static DlqEntryResponse from(DlqEntry entry) {
        return new DlqEntryResponse(
                entry.getJobId(),
                entry.getTenantId(),
                entry.getJobType(),
                entry.getPayload(),
                entry.getTotalAttempts(),
                entry.getFinalError(),
                entry.getDlqStatus(),
                entry.getCreatedAt(),
                entry.getUpdatedAt()
        );
    }
}
