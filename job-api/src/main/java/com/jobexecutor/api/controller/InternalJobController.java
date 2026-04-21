package com.jobexecutor.api.controller;

import com.jobexecutor.api.service.InternalJobCallbackService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * Internal-only endpoints consumed by job-worker nodes.
 * Secured by X-Internal-Secret header (InternalAuthFilter → ROLE_INTERNAL).
 * Not exposed in the public API docs.
 */
@RestController
@RequestMapping("/internal/jobs")
public class InternalJobController {

    private final InternalJobCallbackService callbackService;

    public InternalJobController(InternalJobCallbackService callbackService) {
        this.callbackService = callbackService;
    }

    /** Worker acquired lease and started executing the job. */
    @PostMapping("/{jobId}/running")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRunning(@PathVariable UUID jobId,
                            @RequestBody Map<String, Object> body) {
        String workerId     = (String) body.get("workerId");
        int    attemptNumber = ((Number) body.get("attemptNumber")).intValue();
        callbackService.markRunning(jobId, workerId, attemptNumber);
    }

    /** Job handler returned success. */
    @PostMapping("/{jobId}/completed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markCompleted(@PathVariable UUID jobId,
                              @RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) body.getOrDefault("result", Map.of());
        callbackService.markCompleted(jobId, result);
    }

    /** Job handler failed but retries remain — worker has scheduled a delayed re-publish. */
    @PostMapping("/{jobId}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void scheduleRetry(@PathVariable UUID jobId,
                              @RequestBody Map<String, Object> body) {
        String errorMessage  = (String) body.getOrDefault("errorMessage", "");
        long   delayMs       = ((Number) body.get("delayMs")).longValue();
        int    attemptNumber = ((Number) body.get("attemptNumber")).intValue();
        callbackService.scheduleRetry(jobId, errorMessage, delayMs, attemptNumber);
    }

    /** Job exhausted all retries and has been routed to the DLQ. */
    @PostMapping("/{jobId}/dead")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markDead(@PathVariable UUID jobId,
                         @RequestBody Map<String, Object> body) {
        String errorMessage = (String) body.getOrDefault("errorMessage", "");
        callbackService.markDead(jobId, errorMessage);
    }
}
