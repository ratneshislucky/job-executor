package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.CreateApiKeyRequest;
import com.jobexecutor.api.dto.response.ApiKeyResponse;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.common.model.ApiKey;
import com.jobexecutor.common.model.Tenant;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class ApiKeyManagementService {

    private static final String KEY_PREFIX_PROD = "tq_live_";
    private static final int    RAW_KEY_RANDOM_BYTES = 24; // 32 base64url chars
    private static final int    PREFIX_LENGTH = 12;

    private final ApiKeyRepository apiKeyRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder  passwordEncoder;
    private final SecureRandom     secureRandom = new SecureRandom();

    public ApiKeyManagementService(ApiKeyRepository apiKeyRepository,
                                   TenantRepository tenantRepository,
                                   PasswordEncoder passwordEncoder) {
        this.apiKeyRepository = apiKeyRepository;
        this.tenantRepository = tenantRepository;
        this.passwordEncoder  = passwordEncoder;
    }

    /** Admin path: create a key for any tenant by ID (used to bootstrap the first key). */
    @Transactional
    public ApiKeyResponse createForTenant(UUID tenantId, CreateApiKeyRequest request) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));
        return doCreate(tenant, request);
    }

    @Transactional
    public ApiKeyResponse create(TenantPrincipal principal, CreateApiKeyRequest request) {
        Tenant tenant = tenantRepository.findById(principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));
        return doCreate(tenant, request);
    }

    private ApiKeyResponse doCreate(Tenant tenant, CreateApiKeyRequest request) {
        String rawKey  = generateRawKey();
        String prefix  = rawKey.substring(0, PREFIX_LENGTH);
        String keyHash = passwordEncoder.encode(rawKey);

        ApiKey apiKey = new ApiKey();
        apiKey.setTenant(tenant);
        apiKey.setKeyHash(keyHash);
        apiKey.setKeyPrefix(prefix);
        apiKey.setDescription(request.description());
        apiKey.setActive(true);
        apiKey.setExpiresAt(request.expiresAt());

        apiKey = apiKeyRepository.save(apiKey);
        return ApiKeyResponse.fromWithRawKey(apiKey, rawKey);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> list(TenantPrincipal principal) {
        return apiKeyRepository.findByTenantIdAndIsActiveTrue(principal.tenantId())
                .stream()
                .map(ApiKeyResponse::from)
                .toList();
    }

    @Transactional
    public void revoke(TenantPrincipal principal, UUID keyId) {
        ApiKey apiKey = apiKeyRepository.findById(keyId)
                .filter(k -> k.getTenant().getId().equals(principal.tenantId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "API key not found"));

        apiKey.setActive(false);
        apiKeyRepository.save(apiKey);
    }

    /**
     * Generates a raw API key:  tq_live_ + 32 base64url chars (no padding)
     * Example: tq_live_A3zQpXw9mKvRn2YsUcHdLe7T
     */
    private String generateRawKey() {
        byte[] bytes = new byte[RAW_KEY_RANDOM_BYTES];
        secureRandom.nextBytes(bytes);
        String random = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return KEY_PREFIX_PROD + random;
    }
}
