package com.jobexecutor.api.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        boolean success,
        T data,
        ErrorPayload error,
        Meta meta
) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Meta(Instant timestamp, String warning) {
        public Meta(String warning) {
            this(Instant.now(), warning);
        }
    }

    public record ErrorPayload(String code, String message, Object details) {}

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, new Meta(Instant.now(), null));
    }

    public static <T> ApiResponse<T> ok(T data, Meta meta) {
        return new ApiResponse<>(true, data, null, meta);
    }

    public static ApiResponse<Void> fail(String code, String message) {
        return new ApiResponse<>(false, null, new ErrorPayload(code, message, null),
                new Meta(Instant.now(), null));
    }

    public static ApiResponse<Void> fail(String code, String message, Object details) {
        return new ApiResponse<>(false, null, new ErrorPayload(code, message, details),
                new Meta(Instant.now(), null));
    }
}
