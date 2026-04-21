package com.jobexecutor.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutor.api.dto.response.TenantProvisionResponse;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.SecurityConfig;
import com.jobexecutor.api.service.ApiKeyManagementService;
import com.jobexecutor.api.service.TenantProvisioningService;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminTenantController.class)
@Import(SecurityConfig.class)
class AdminTenantControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  TenantProvisioningService provisioningService;
    @MockBean  ApiKeyManagementService   apiKeyService;
    @MockBean  ApiKeyRepository          apiKeyRepository;
    @MockBean  TenantRepository          tenantRepository;

    private static final UUID TENANT_ID = UUID.randomUUID();

    // ── POST /admin/tenants ──────────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "ADMIN")
    void createTenant_returns201_withTenantDetails() throws Exception {
        when(provisioningService.create(any())).thenReturn(sampleResponse());

        var body = Map.of(
                "name", "Acme Corp",
                "slug", "acme-corp"
        );

        mockMvc.perform(post("/admin/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.slug").value("acme-corp"))
                .andExpect(jsonPath("$.data.kafkaJobTopic").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createTenant_returns400_whenSlugHasInvalidChars() throws Exception {
        var body = Map.of("name", "Bad Slug", "slug", "Bad Slug!");

        mockMvc.perform(post("/admin/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void createTenant_returns409_whenSlugExists() throws Exception {
        when(provisioningService.create(any()))
                .thenThrow(new ResponseStatusException(CONFLICT, "Tenant with slug 'acme-corp' already exists"));

        var body = Map.of("name", "Dupe", "slug", "acme-corp");
        mockMvc.perform(post("/admin/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isConflict());
    }

    @Test
    void createTenant_returns401_withoutAdminRole() throws Exception {
        var body = Map.of("name", "Acme", "slug", "acme");
        mockMvc.perform(post("/admin/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isUnauthorized());
    }

    // ── GET /admin/tenants ───────────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "ADMIN")
    void listTenants_returns200_withList() throws Exception {
        when(provisioningService.listAll()).thenReturn(List.of(sampleResponse()));

        mockMvc.perform(get("/admin/tenants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].tenantId").value(TENANT_ID.toString()));
    }

    // ── GET /admin/tenants/{id} ──────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "ADMIN")
    void getTenant_returns200() throws Exception {
        when(provisioningService.getById(TENANT_ID)).thenReturn(sampleResponse());

        mockMvc.perform(get("/admin/tenants/{id}", TENANT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(TENANT_ID.toString()));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void getTenant_returns404_whenNotFound() throws Exception {
        when(provisioningService.getById(TENANT_ID))
                .thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "not found"));

        mockMvc.perform(get("/admin/tenants/{id}", TENANT_ID))
                .andExpect(status().isNotFound());
    }

    // ── PATCH /admin/tenants/{id} ────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "ADMIN")
    void updateTenant_returns200_withUpdatedData() throws Exception {
        when(provisioningService.update(eq(TENANT_ID), any())).thenReturn(sampleResponse());

        var body = Map.of("name", "Acme Corporation");
        mockMvc.perform(patch("/admin/tenants/{id}", TENANT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(TENANT_ID.toString()));
    }

    // ── DELETE /admin/tenants/{id} ───────────────────────────────────────────

    @Test
    @WithMockUser(roles = "ADMIN")
    void deactivateTenant_returns204() throws Exception {
        doNothing().when(provisioningService).deactivate(TENANT_ID);

        mockMvc.perform(delete("/admin/tenants/{id}", TENANT_ID))
                .andExpect(status().isNoContent());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private TenantProvisionResponse sampleResponse() {
        return new TenantProvisionResponse(
                TENANT_ID, "Acme Corp", "acme-corp",
                "jobs." + TENANT_ID, "jobs.dlq." + TENANT_ID,
                new TenantProvisionResponse.QuotaConfig(100, 10, 24),
                new TenantProvisionResponse.RetryConfig(5, 1000L, 300000L, BackoffStrategy.EXPONENTIAL, true),
                Instant.now()
        );
    }
}
