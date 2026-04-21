package com.jobexecutor.api.dto.request;

import jakarta.validation.constraints.NotBlank;

public record DiscardDlqRequest(

        @NotBlank
        String reason
) {}
