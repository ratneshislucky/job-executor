package com.jobexecutor.api.dto.request;

import jakarta.validation.Valid;

public record UpdateTenantRequest(

        String name,

        @Valid
        CreateTenantRequest.QuotaConfigRequest quota,

        @Valid
        CreateTenantRequest.RetryConfigRequest retry
) {}
