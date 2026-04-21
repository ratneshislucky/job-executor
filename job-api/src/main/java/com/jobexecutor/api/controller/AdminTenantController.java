package com.jobexecutor.api.controller;

import com.jobexecutor.api.dto.request.CreateApiKeyRequest;
import com.jobexecutor.api.dto.request.CreateTenantRequest;
import com.jobexecutor.api.dto.request.UpdateTenantRequest;
import com.jobexecutor.api.dto.response.ApiKeyResponse;
import com.jobexecutor.api.dto.response.ApiResponse;
import com.jobexecutor.api.dto.response.TenantProvisionResponse;
import com.jobexecutor.api.service.ApiKeyManagementService;
import com.jobexecutor.api.service.TenantProvisioningService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Platform admin endpoints for tenant lifecycle management.
 * Secured by X-Admin-Secret header (see AdminAuthFilter).
 * These endpoints are NOT reachable via the public API gateway —
 * bind to an internal port or restrict at the network level.
 */
@RestController
@RequestMapping("/admin/tenants")
public class AdminTenantController {

    private final TenantProvisioningService provisioningService;
    private final ApiKeyManagementService   apiKeyService;

    public AdminTenantController(TenantProvisioningService provisioningService,
                                 ApiKeyManagementService apiKeyService) {
        this.provisioningService = provisioningService;
        this.apiKeyService       = apiKeyService;
    }

    /**
     * Create a new tenant.
     * Also provisions per-tenant Kafka topics atomically.
     *
     * POST /admin/tenants
     * Headers: X-Admin-Secret: {secret}
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TenantProvisionResponse> create(@Valid @RequestBody CreateTenantRequest request) {
        return ApiResponse.ok(provisioningService.create(request));
    }

    /**
     * List all tenants (active and inactive).
     *
     * GET /admin/tenants
     */
    @GetMapping
    public ApiResponse<List<TenantProvisionResponse>> listAll() {
        return ApiResponse.ok(provisioningService.listAll());
    }

    /**
     * Get a single tenant by ID.
     *
     * GET /admin/tenants/{tenantId}
     */
    @GetMapping("/{tenantId}")
    public ApiResponse<TenantProvisionResponse> getOne(@PathVariable UUID tenantId) {
        return ApiResponse.ok(provisioningService.getById(tenantId));
    }

    /**
     * Update tenant name, quota config, or retry config.
     * All fields are optional — only supplied fields are updated.
     *
     * PATCH /admin/tenants/{tenantId}
     */
    @PatchMapping("/{tenantId}")
    public ApiResponse<TenantProvisionResponse> update(@PathVariable UUID tenantId,
                                                       @Valid @RequestBody UpdateTenantRequest request) {
        return ApiResponse.ok(provisioningService.update(tenantId, request));
    }

    /**
     * Deactivate a tenant. Marks isActive=false and deletes Kafka topics (best-effort).
     * Does NOT delete Postgres data — jobs/runs/dlq entries are retained for audit.
     *
     * DELETE /admin/tenants/{tenantId}
     */
    @DeleteMapping("/{tenantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID tenantId) {
        provisioningService.deactivate(tenantId);
    }

    /** Bootstrap the first API key for a tenant. */
    @PostMapping("/{tenantId}/api-keys")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApiKeyResponse> createApiKey(@PathVariable UUID tenantId,
                                                    @Valid @RequestBody CreateApiKeyRequest request) {
        ApiKeyResponse response = apiKeyService.createForTenant(tenantId, request);
        return ApiResponse.ok(response, new ApiResponse.Meta("Store this key securely — it will not be shown again."));
    }
}
