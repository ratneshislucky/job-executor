package com.jobexecutor.api.controller;

import com.jobexecutor.api.dto.request.SubmitJobRequest;
import com.jobexecutor.api.dto.response.ApiResponse;
import com.jobexecutor.api.dto.response.JobEventResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.JobService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/jobs")
public class JobController {

    private final JobService jobService;

    public JobController(JobService jobService) {
        this.jobService = jobService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<JobResponse> submit(
            @AuthenticationPrincipal TenantPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitJobRequest request) {
        return ApiResponse.ok(jobService.submit(principal, idempotencyKey, request));
    }

    @GetMapping("/{jobId}")
    public ApiResponse<JobResponse> getJob(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId) {
        return ApiResponse.ok(jobService.getJob(principal, jobId));
    }

    @GetMapping
    public ApiResponse<PagedResponse<JobResponse>> listJobs(
            @AuthenticationPrincipal TenantPrincipal principal,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit) {
        limit = Math.min(limit, 100);
        return ApiResponse.ok(jobService.listJobs(principal, status, cursor, limit));
    }

    @DeleteMapping("/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelJob(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId) {
        jobService.cancelJob(principal, jobId);
    }

    @GetMapping("/{jobId}/runs")
    public ApiResponse<List<JobResponse.JobRunSummary>> listRuns(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId) {
        return ApiResponse.ok(jobService.listRuns(principal, jobId));
    }

    @GetMapping("/{jobId}/events")
    public ApiResponse<List<JobEventResponse>> listEvents(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId) {
        return ApiResponse.ok(jobService.listEvents(principal, jobId));
    }
}
