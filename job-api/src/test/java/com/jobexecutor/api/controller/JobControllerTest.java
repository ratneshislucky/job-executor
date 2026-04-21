package com.jobexecutor.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.SecurityConfig;
import com.jobexecutor.api.dto.request.SubmitJobRequest;
import com.jobexecutor.api.dto.response.JobEventResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.JobService;
import com.jobexecutor.common.exception.JobNotFoundException;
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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(JobController.class)
@Import(SecurityConfig.class)
class JobControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  JobService jobService;
    @MockBean  ApiKeyRepository apiKeyRepository;
    @MockBean  TenantRepository tenantRepository;

    private static final UUID TENANT_ID = UUID.randomUUID();
    private static final UUID JOB_ID    = UUID.randomUUID();

    // ── POST /jobs ───────────────────────────────────────────────────────────

    @Test
    void postJobs_returns202_withJobResponse() throws Exception {
        var response = minimalJobResponse(JOB_ID, TENANT_ID);
        when(jobService.submit(any(), isNull(), any())).thenReturn(response);

        var body = Map.of("type", "email.send", "payload", Map.of("to", "u@x.com"));
        mockMvc.perform(post("/jobs")
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.jobId").value(JOB_ID.toString()))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    void postJobs_withIdempotencyKey_passesKeyToService() throws Exception {
        var response = minimalJobResponse(JOB_ID, TENANT_ID);
        when(jobService.submit(any(), eq("idem-123"), any())).thenReturn(response);

        var body = Map.of("type", "email.send", "payload", Map.of());
        mockMvc.perform(post("/jobs")
                        .with(tenantAuth())
                        .header("Idempotency-Key", "idem-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.jobId").value(JOB_ID.toString()));

        verify(jobService).submit(any(), eq("idem-123"), any());
    }

    @Test
    void postJobs_returns400_whenTypeIsMissing() throws Exception {
        var body = Map.of("payload", Map.of("to", "u@x.com"));
        mockMvc.perform(post("/jobs")
                        .with(tenantAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void postJobs_returns401_whenNotAuthenticated() throws Exception {
        var body = Map.of("type", "email.send", "payload", Map.of());
        mockMvc.perform(post("/jobs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isUnauthorized());
    }

    // ── GET /jobs/{id} ───────────────────────────────────────────────────────

    @Test
    void getJob_returns200_withJobDetails() throws Exception {
        when(jobService.getJob(any(), eq(JOB_ID))).thenReturn(minimalJobResponse(JOB_ID, TENANT_ID));

        mockMvc.perform(get("/jobs/{id}", JOB_ID).with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(JOB_ID.toString()))
                .andExpect(jsonPath("$.data.type").value("email.send"));
    }

    @Test
    void getJob_returns404_whenNotFound() throws Exception {
        when(jobService.getJob(any(), eq(JOB_ID))).thenThrow(new JobNotFoundException(JOB_ID));

        mockMvc.perform(get("/jobs/{id}", JOB_ID).with(tenantAuth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("JOB_NOT_FOUND"));
    }

    // ── GET /jobs ────────────────────────────────────────────────────────────

    @Test
    void listJobs_returns200_withPaginatedResults() throws Exception {
        var page = new PagedResponse<>(
                List.of(minimalJobResponse(JOB_ID, TENANT_ID)), 20, false, null);
        when(jobService.listJobs(any(), isNull(), isNull(), eq(20))).thenReturn(page);

        mockMvc.perform(get("/jobs").with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.items[0].jobId").value(JOB_ID.toString()))
                .andExpect(jsonPath("$.data.hasMore").value(false));
    }

    @Test
    void listJobs_capsLimitAt100() throws Exception {
        var page = new PagedResponse<JobResponse>(List.of(), 100, false, null);
        when(jobService.listJobs(any(), any(), any(), eq(100))).thenReturn(page);

        mockMvc.perform(get("/jobs").with(tenantAuth()).param("limit", "9999"))
                .andExpect(status().isOk());

        verify(jobService).listJobs(any(), any(), any(), eq(100));
    }

    @Test
    void listJobs_withStatusFilter_passesStatusToService() throws Exception {
        var page = new PagedResponse<JobResponse>(List.of(), 20, false, null);
        when(jobService.listJobs(any(), eq("FAILED"), any(), anyInt())).thenReturn(page);

        mockMvc.perform(get("/jobs").with(tenantAuth()).param("status", "FAILED"))
                .andExpect(status().isOk());

        verify(jobService).listJobs(any(), eq("FAILED"), any(), anyInt());
    }

    // ── DELETE /jobs/{id} ────────────────────────────────────────────────────

    @Test
    void deleteJob_returns204_onSuccess() throws Exception {
        doNothing().when(jobService).cancelJob(any(), eq(JOB_ID));

        mockMvc.perform(delete("/jobs/{id}", JOB_ID).with(tenantAuth()))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteJob_returns409_whenJobNotPending() throws Exception {
        doThrow(new IllegalStateException("Only PENDING jobs can be cancelled; current status: RUNNING"))
                .when(jobService).cancelJob(any(), eq(JOB_ID));

        mockMvc.perform(delete("/jobs/{id}", JOB_ID).with(tenantAuth()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_STATE_TRANSITION"));
    }

    // ── GET /jobs/{id}/runs ──────────────────────────────────────────────────

    @Test
    void listRuns_returns200_withRunList() throws Exception {
        when(jobService.listRuns(any(), eq(JOB_ID))).thenReturn(List.of());

        mockMvc.perform(get("/jobs/{id}/runs", JOB_ID).with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    // ── GET /jobs/{id}/events ────────────────────────────────────────────────

    @Test
    void listEvents_returns200_withEventList() throws Exception {
        var event = new JobEventResponse(
                UUID.randomUUID(), JOB_ID, "SUBMITTED", "api", null, Instant.now());
        when(jobService.listEvents(any(), eq(JOB_ID))).thenReturn(List.of(event));

        mockMvc.perform(get("/jobs/{id}/events", JOB_ID).with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data[0].eventType").value("SUBMITTED"))
                .andExpect(jsonPath("$.data[0].actor").value("api"));
    }

    @Test
    void listEvents_returns404_whenJobNotFound() throws Exception {
        when(jobService.listEvents(any(), eq(JOB_ID))).thenThrow(new JobNotFoundException(JOB_ID));

        mockMvc.perform(get("/jobs/{id}/events", JOB_ID).with(tenantAuth()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("JOB_NOT_FOUND"));
    }

    @Test
    void listEvents_returnsEmptyList_whenNoEvents() throws Exception {
        when(jobService.listEvents(any(), eq(JOB_ID))).thenReturn(List.of());

        mockMvc.perform(get("/jobs/{id}/events", JOB_ID).with(tenantAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private org.springframework.test.web.servlet.request.RequestPostProcessor tenantAuth() {
        var principal = new TenantPrincipal(TENANT_ID, "acme");
        var auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_TENANT")));
        return authentication(auth);
    }

    private JobResponse minimalJobResponse(UUID jobId, UUID tenantId) {
        return new JobResponse(
                jobId, tenantId, "email.send", JobStatus.PENDING,
                (short) 5, Instant.now(), (short) 0, (short) 5,
                null, Map.of(), null, Instant.now(), Instant.now(), null
        );
    }
}
