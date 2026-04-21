package com.jobexecutor.api.controller;

import com.jobexecutor.api.dto.request.CreateApiKeyRequest;
import com.jobexecutor.api.dto.response.ApiResponse;
import com.jobexecutor.api.dto.response.ApiKeyResponse;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.ApiKeyManagementService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Tenant self-service API key management.
 * A tenant authenticates with an existing API key and can create/list/revoke their own keys.
 */
@RestController
@RequestMapping("/tenant/api-keys")
public class ApiKeyController {

    private final ApiKeyManagementService apiKeyManagementService;

    public ApiKeyController(ApiKeyManagementService apiKeyManagementService) {
        this.apiKeyManagementService = apiKeyManagementService;
    }

    /**
     * List all active API keys for the authenticated tenant.
     * Raw keys and hashes are never returned.
     *
     * GET /tenant/api-keys
     */
    @GetMapping
    public ApiResponse<List<ApiKeyResponse>> list(@AuthenticationPrincipal TenantPrincipal principal) {
        return ApiResponse.ok(apiKeyManagementService.list(principal));
    }

    /**
     * Create a new API key for the authenticated tenant.
     * The raw key is returned ONLY in this response — store it securely.
     *
     * POST /tenant/api-keys
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ApiKeyResponse> create(@AuthenticationPrincipal TenantPrincipal principal,
                                              @Valid @RequestBody CreateApiKeyRequest request) {
        ApiKeyResponse response = apiKeyManagementService.create(principal, request);
        return ApiResponse.ok(response, new ApiResponse.Meta("Store this key securely — it will not be shown again."));
    }

    /**
     * Revoke an API key immediately.
     * Subsequent requests using this key will receive 401.
     *
     * DELETE /tenant/api-keys/{keyId}
     */
    @DeleteMapping("/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal TenantPrincipal principal,
                       @PathVariable UUID keyId) {
        apiKeyManagementService.revoke(principal, keyId);
    }
}
