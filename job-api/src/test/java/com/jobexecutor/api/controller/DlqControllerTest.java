package com.jobexecutor.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutor.api.dto.response.DlqEntryResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.SecurityConfig;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.DlqService;
import com.jobexecutor.common.model.enums.DlqStatus;
import com.jobexecutor.common.model.enums.JobStatus;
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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(DlqController.class)
@Import(SecurityConfig.class)
class DlqControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  DlqService dlqService;
    @MockBean  ApiKeyRepository apiKeyRepository;
    @MockBean  TenantRepository tenantRepository;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID JOB_ID    = UUID.randomUUID();

    // ── GET /dlq ─────────────────────────────────────────────────────────────

    @Test
    void listPending_returns200_withEntries() throws Exception {
        var entry = new DlqEntryResponse(JOB_ID, TENANT_ID, "email.send",
                Map.of(), 5, "timeout", DlqStatus.PENDING_REVIEW, Instant.now(), Instant.now());
        var page = new PagedResponse<>(List.of(entry), 20, false, null);
        when(dlqService.listPending(any(), eq(20))).thenReturn(page);

        mockMvc.perform(get("/dlq").with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].jobId").value(JOB_ID.toString()))
                .andExpect(jsonPath("$.data.items[0].dlqStatus").value("PENDING_REVIEW"));
    }

    @Test
    void listPending_capsLimitAt100() throws Exception {
        var page = new PagedResponse<DlqEntryResponse>(List.of(), 100, false, null);
        when(dlqService.listPending(any(), eq(100))).thenReturn(page);

        mockMvc.perform(get("/dlq").with(tenantAuth()).param("limit", "500"))
                .andExpect(status().isOk());

        verify(dlqService).listPending(any(), eq(100));
    }

    // ── POST /dlq/{id}/replay ────────────────────────────────────────────────

    @Test
    void replay_returns202_withNewJobResponse() throws Exception {
        var jobResponse = new JobResponse(UUID.randomUUID(), TENANT_ID, "email.send",
                JobStatus.PENDING, (short) 5, Instant.now(), (short) 0, (short) 5,
                null, Map.of(), null, Instant.now(), Instant.now(), null);
        when(dlqService.replay(any(), eq(JOB_ID), any())).thenReturn(jobResponse);

        mockMvc.perform(post("/dlq/{id}/replay", JOB_ID)
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void replay_returns404_whenEntryNotFound() throws Exception {
        when(dlqService.replay(any(), eq(JOB_ID), any()))
                .thenThrow(new ResponseStatusException(NOT_FOUND, "DLQ entry not found"));

        mockMvc.perform(post("/dlq/{id}/replay", JOB_ID)
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void replay_returns409_whenAlreadyReplayed() throws Exception {
        when(dlqService.replay(any(), eq(JOB_ID), any()))
                .thenThrow(new ResponseStatusException(CONFLICT, "Entry already REPLAYED"));

        mockMvc.perform(post("/dlq/{id}/replay", JOB_ID)
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict());
    }

    // ── POST /dlq/{id}/discard ───────────────────────────────────────────────

    @Test
    void discard_returns204_onSuccess() throws Exception {
        doNothing().when(dlqService).discard(any(), eq(JOB_ID), any());

        mockMvc.perform(post("/dlq/{id}/discard", JOB_ID)
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"stale data\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void discard_returns400_whenReasonMissing() throws Exception {
        mockMvc.perform(post("/dlq/{id}/discard", JOB_ID)
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private org.springframework.test.web.servlet.request.RequestPostProcessor tenantAuth() {
        var principal = new TenantPrincipal(TENANT_ID, "acme");
        var auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_TENANT")));
        return authentication(auth);
    }
}
