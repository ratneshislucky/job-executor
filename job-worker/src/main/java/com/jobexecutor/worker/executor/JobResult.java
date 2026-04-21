package com.jobexecutor.worker.executor;

import java.util.Map;

public record JobResult(boolean success, Map<String, Object> data, String errorMessage) {

    public static JobResult success(Map<String, Object> data) {
        return new JobResult(true, data, null);
    }

    public static JobResult failure(String errorMessage) {
        return new JobResult(false, null, errorMessage);
    }
}
