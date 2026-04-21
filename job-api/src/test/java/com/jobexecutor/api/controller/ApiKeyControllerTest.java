package com.jobexecutor.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutor.api.dto.response.ApiKeyResponse;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.SecurityConfig;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.ApiKeyManagementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ApiKeyController.class)
@Import(SecurityConfig.class)
class ApiKeyControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  ApiKeyManagementService apiKeyManagementService;
    @MockBean  ApiKeyRepository        apiKeyRepository;
    @MockBean  TenantRepository        tenantRepository;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID KEY_ID    = UUID.randomUUID();

    // ── GET /tenant/api-keys ─────────────────────────────────────────────────

    @Test
    void listKeys_returns200_withKeyList() throws Exception {
        var key = new ApiKeyResponse(KEY_ID, "tq_live_xxxx", "CI/CD Key",
                true, null, null, Instant.now(), null);
        when(apiKeyManagementService.list(any())).thenReturn(List.of(key));

        mockMvc.perform(get("/tenant/api-keys").with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].keyId").value(KEY_ID.toString()))
                .andExpect(jsonPath("$.data[0].rawKey").doesNotExist());
    }

    @Test
    void listKeys_returns401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/tenant/api-keys"))
                .andExpect(status().isUnauthorized());
    }

    // ── POST /tenant/api-keys ────────────────────────────────────────────────

    @Test
    void createKey_returns201_withRawKey() throws Exception {
        var response = new ApiKeyResponse(KEY_ID, "tq_live_xxxx", "New Key",
                true, null, null, Instant.now(), "tq_live_xxxxxxxxxxxxxxxxxxxxxxxxxxxx");
        when(apiKeyManagementService.create(any(), any())).thenReturn(response);

        var body = Map.of("description", "New Key");
        mockMvc.perform(post("/tenant/api-keys")
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.rawKey").value("tq_live_xxxxxxxxxxxxxxxxxxxxxxxxxxxx"))
                .andExpect(jsonPath("$.meta.warning").exists());
    }

    @Test
    void createKey_withExpiry_passesExpiryToService() throws Exception {
        var response = new ApiKeyResponse(KEY_ID, "tq_live_xxxx", "Expiring",
                true, null, Instant.now().plusSeconds(3600), Instant.now(), "tq_live_abc");
        when(apiKeyManagementService.create(any(), any())).thenReturn(response);

        var body = Map.of(
                "description", "Expiring Key",
                "expiresAt", Instant.now().plusSeconds(86400).toString()
        );
        mockMvc.perform(post("/tenant/api-keys")
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.expiresAt").exists());
    }

    // ── DELETE /tenant/api-keys/{keyId} ─────────────────────────────────────

    @Test
    void revokeKey_returns204() throws Exception {
        doNothing().when(apiKeyManagementService).revoke(any(), eq(KEY_ID));

        mockMvc.perform(delete("/tenant/api-keys/{keyId}", KEY_ID).with(tenantAuth()))
                .andExpect(status().isNoContent());
    }

    @Test
    void revokeKey_returns404_whenKeyNotFound() throws Exception {
        doThrow(new ResponseStatusException(NOT_FOUND, "API key not found"))
                .when(apiKeyManagementService).revoke(any(), eq(KEY_ID));

        mockMvc.perform(delete("/tenant/api-keys/{keyId}", KEY_ID).with(tenantAuth()))
                .andExpect(status().isNotFound());
    }

    @Test
    void revokeKey_returns401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/tenant/api-keys/{keyId}", KEY_ID))
                .andExpect(status().isUnauthorized());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private org.springframework.test.web.servlet.request.RequestPostProcessor tenantAuth() {
        var principal = new TenantPrincipal(TENANT_ID, "acme");
        var auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_TENANT")));
        return authentication(auth);
    }
}
