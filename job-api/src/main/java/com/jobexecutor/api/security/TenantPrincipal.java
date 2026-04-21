package com.jobexecutor.api.security;

import com.jobexecutor.common.model.Tenant;

import java.util.UUID;

public record TenantPrincipal(UUID tenantId, String slug) {

    public static TenantPrincipal from(Tenant tenant) {
        return new TenantPrincipal(tenant.getId(), tenant.getSlug());
    }
}
