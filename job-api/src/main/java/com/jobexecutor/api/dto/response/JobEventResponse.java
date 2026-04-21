package com.jobexecutor.api.dto.response;

import com.jobexecutor.common.model.JobEvent;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record JobEventResponse(
        UUID        id,
        UUID        jobId,
        String      eventType,
        String      actor,
        Map<String, Object> detail,
        Instant     occurredAt
) {
    public static JobEventResponse from(JobEvent e) {
        return new JobEventResponse(
                e.getId(),
                e.getJobId(),
                e.getEventType(),
                e.getActor(),
                e.getDetail(),
                e.getOccurredAt()
        );
    }
}
