package com.jobexecutor.api.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record SubmitJobRequest(

        @NotBlank
        @Size(max = 128)
        String type,

        @NotNull
        Map<String, Object> payload,

        @Valid
        JobOptions options
) {}
