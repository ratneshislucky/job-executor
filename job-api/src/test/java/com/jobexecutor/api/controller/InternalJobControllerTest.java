package com.jobexecutor.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.api.security.SecurityConfig;
import com.jobexecutor.api.service.InternalJobCallbackService;
import com.jobexecutor.common.exception.JobNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(InternalJobController.class)
@Import(SecurityConfig.class)
class InternalJobControllerTest {

    @Autowired MockMvc      mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  InternalJobCallbackService callbackService;
    @MockBean  ApiKeyRepository           apiKeyRepository;
    @MockBean  TenantRepository           tenantRepository;

    private static final UUID JOB_ID = UUID.randomUUID();

    // ── /running ─────────────────────────────────────────────────────────────

    @Test
    void markRunning_returns204_onSuccess() throws Exception {
        doNothing().when(callbackService).markRunning(eq(JOB_ID), anyString(), anyInt());

        mockMvc.perform(post("/internal/jobs/{id}/running", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("workerId", "w-1", "attemptNumber", 1))))
                .andExpect(status().isNoContent());

        verify(callbackService).markRunning(JOB_ID, "w-1", 1);
    }

    @Test
    void markRunning_returns404_whenJobNotFound() throws Exception {
        doThrow(new JobNotFoundException(JOB_ID))
                .when(callbackService).markRunning(eq(JOB_ID), anyString(), anyInt());

        mockMvc.perform(post("/internal/jobs/{id}/running", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("workerId", "w-1", "attemptNumber", 1))))
                .andExpect(status().isNotFound());
    }

    // ── /completed ───────────────────────────────────────────────────────────

    @Test
    void markCompleted_returns204_onSuccess() throws Exception {
        doNothing().when(callbackService).markCompleted(eq(JOB_ID), any());

        mockMvc.perform(post("/internal/jobs/{id}/completed", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("result", Map.of("messageId", "msg-42")))))
                .andExpect(status().isNoContent());

        verify(callbackService).markCompleted(eq(JOB_ID), anyMap());
    }

    @Test
    void markCompleted_handlesEmptyResult() throws Exception {
        doNothing().when(callbackService).markCompleted(eq(JOB_ID), any());

        mockMvc.perform(post("/internal/jobs/{id}/completed", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());
    }

    // ── /retry ────────────────────────────────────────────────────────────────

    @Test
    void scheduleRetry_returns204_onSuccess() throws Exception {
        doNothing().when(callbackService).scheduleRetry(eq(JOB_ID), anyString(), anyLong(), anyInt());

        mockMvc.perform(post("/internal/jobs/{id}/retry", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "errorMessage", "timeout",
                                "delayMs", 5000,
                                "attemptNumber", 2))))
                .andExpect(status().isNoContent());

        verify(callbackService).scheduleRetry(JOB_ID, "timeout", 5000L, 2);
    }

    // ── /dead ─────────────────────────────────────────────────────────────────

    @Test
    void markDead_returns204_onSuccess() throws Exception {
        doNothing().when(callbackService).markDead(eq(JOB_ID), anyString());

        mockMvc.perform(post("/internal/jobs/{id}/dead", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("errorMessage", "out of retries"))))
                .andExpect(status().isNoContent());

        verify(callbackService).markDead(JOB_ID, "out of retries");
    }

    @Test
    void markDead_withoutErrorMessage_usesDefault() throws Exception {
        doNothing().when(callbackService).markDead(eq(JOB_ID), anyString());

        mockMvc.perform(post("/internal/jobs/{id}/dead", JOB_ID)
                        .with(internalAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent());

        verify(callbackService).markDead(eq(JOB_ID), eq(""));
    }

    // ── security ──────────────────────────────────────────────────────────────

    @Test
    void allEndpoints_return401_withoutInternalAuth() throws Exception {
        mockMvc.perform(post("/internal/jobs/{id}/running", JOB_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private org.springframework.test.web.servlet.request.RequestPostProcessor internalAuth() {
        var auth = new UsernamePasswordAuthenticationToken(
                "internal-worker", null, List.of(new SimpleGrantedAuthority("ROLE_INTERNAL")));
        return authentication(auth);
    }
}
