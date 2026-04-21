package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.CreateApiKeyRequest;
import com.jobexecutor.api.dto.response.ApiKeyResponse;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.common.model.ApiKey;
import com.jobexecutor.common.model.Tenant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiKeyManagementServiceTest {

    @Mock ApiKeyRepository apiKeyRepository;
    @Mock TenantRepository  tenantRepository;
    @Mock PasswordEncoder   passwordEncoder;

    @InjectMocks ApiKeyManagementService service;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private final TenantPrincipal principal = new TenantPrincipal(TENANT_ID, "acme");

    // ── create ───────────────────────────────────────────────────────────────

    @Test
    void create_generatesRawKey_returnsItOnce() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant()));
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$12$hashed");

        ArgumentCaptor<ApiKey> captor = ArgumentCaptor.forClass(ApiKey.class);
        ApiKey savedKey = savedApiKey();
        when(apiKeyRepository.save(captor.capture())).thenReturn(savedKey);

        var request = new CreateApiKeyRequest("CI/CD Key", null);
        ApiKeyResponse response = service.create(principal, request);

        assertThat(response.rawKey()).isNotNull();
        assertThat(response.rawKey()).startsWith("tq_live_");
        assertThat(response.rawKey().length()).isGreaterThan(12);

        ApiKey captured = captor.getValue();
        assertThat(captured.getKeyPrefix()).hasSize(12);
        assertThat(captured.getKeyHash()).isEqualTo("$2a$12$hashed");
        assertThat(captured.isActive()).isTrue();
        verify(passwordEncoder).encode(anyString());
    }

    @Test
    void create_withExpiry_setsExpiresAt() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant()));
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$12$hashed");

        Instant expiry = Instant.now().plusSeconds(86400);
        ApiKey savedKey = savedApiKey();
        savedKey.setExpiresAt(expiry);
        when(apiKeyRepository.save(any())).thenReturn(savedKey);

        ApiKeyResponse response = service.create(principal, new CreateApiKeyRequest("Expiring Key", expiry));
        assertThat(response.expiresAt()).isEqualTo(expiry);
    }

    @Test
    void create_throws404_whenTenantNotFound() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(principal, new CreateApiKeyRequest(null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void create_rawKeyPrefixMatchesStoredPrefix() {
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(tenant()));
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$12$hashed");

        ArgumentCaptor<ApiKey> captor = ArgumentCaptor.forClass(ApiKey.class);
        when(apiKeyRepository.save(captor.capture())).thenReturn(savedApiKey());

        ApiKeyResponse response = service.create(principal, new CreateApiKeyRequest(null, null));

        String rawKey = response.rawKey();
        ApiKey captured = captor.getValue();
        assertThat(rawKey.substring(0, 12)).isEqualTo(captured.getKeyPrefix());
    }

    // ── list ─────────────────────────────────────────────────────────────────

    @Test
    void list_returnsActiveKeysWithoutRawKey() {
        ApiKey key = savedApiKey();
        when(apiKeyRepository.findByTenantIdAndIsActiveTrue(TENANT_ID)).thenReturn(List.of(key));

        List<ApiKeyResponse> responses = service.list(principal);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).rawKey()).isNull();
        assertThat(responses.get(0).keyId()).isEqualTo(key.getId());
    }

    @Test
    void list_returnsEmptyList_whenNoKeys() {
        when(apiKeyRepository.findByTenantIdAndIsActiveTrue(TENANT_ID)).thenReturn(List.of());
        assertThat(service.list(principal)).isEmpty();
    }

    // ── revoke ───────────────────────────────────────────────────────────────

    @Test
    void revoke_setsActiveToFalse() {
        UUID keyId = UUID.randomUUID();
        ApiKey key = savedApiKey();
        key.setId(keyId);
        key.getTenant().setId(TENANT_ID);
        when(apiKeyRepository.findById(keyId)).thenReturn(Optional.of(key));

        service.revoke(principal, keyId);

        assertThat(key.isActive()).isFalse();
        verify(apiKeyRepository).save(key);
    }

    @Test
    void revoke_throws404_whenKeyBelongsToAnotherTenant() {
        UUID keyId = UUID.randomUUID();
        ApiKey key = savedApiKey();
        key.setId(keyId);
        key.getTenant().setId(UUID.randomUUID()); // different tenant
        when(apiKeyRepository.findById(keyId)).thenReturn(Optional.of(key));

        assertThatThrownBy(() -> service.revoke(principal, keyId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void revoke_throws404_whenKeyDoesNotExist() {
        UUID keyId = UUID.randomUUID();
        when(apiKeyRepository.findById(keyId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.revoke(principal, keyId))
                .isInstanceOf(ResponseStatusException.class);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(TENANT_ID);
        t.setSlug("acme");
        t.setActive(true);
        return t;
    }

    private ApiKey savedApiKey() {
        ApiKey k = new ApiKey();
        k.setId(UUID.randomUUID());
        k.setTenant(tenant());
        k.setKeyPrefix("tq_live_xxxx");
        k.setKeyHash("$2a$12$hashed");
        k.setActive(true);
        return k;
    }
}
