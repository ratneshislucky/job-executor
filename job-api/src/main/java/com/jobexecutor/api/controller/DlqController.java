package com.jobexecutor.api.controller;

import com.jobexecutor.api.dto.request.DiscardDlqRequest;
import com.jobexecutor.api.dto.request.ReplayDlqRequest;
import com.jobexecutor.api.dto.response.ApiResponse;
import com.jobexecutor.api.dto.response.DlqEntryResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.api.service.DlqService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/dlq")
public class DlqController {

    private final DlqService dlqService;

    public DlqController(DlqService dlqService) {
        this.dlqService = dlqService;
    }

    @GetMapping
    public ApiResponse<PagedResponse<DlqEntryResponse>> listPending(
            @AuthenticationPrincipal TenantPrincipal principal,
            @RequestParam(defaultValue = "20") int limit) {
        limit = Math.min(limit, 100);
        return ApiResponse.ok(dlqService.listPending(principal, limit));
    }

    @PostMapping("/{jobId}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<JobResponse> replay(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId,
            @Valid @RequestBody ReplayDlqRequest request) {
        return ApiResponse.ok(dlqService.replay(principal, jobId, request));
    }

    @PostMapping("/{jobId}/discard")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discard(
            @AuthenticationPrincipal TenantPrincipal principal,
            @PathVariable UUID jobId,
            @Valid @RequestBody DiscardDlqRequest request) {
        dlqService.discard(principal, jobId, request);
    }
}
