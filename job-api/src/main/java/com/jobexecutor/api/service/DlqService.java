package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.DiscardDlqRequest;
import com.jobexecutor.api.dto.request.ReplayDlqRequest;
import com.jobexecutor.api.dto.request.SubmitJobRequest;
import com.jobexecutor.api.dto.response.DlqEntryResponse;
import com.jobexecutor.api.dto.response.JobResponse;
import com.jobexecutor.api.dto.response.PagedResponse;
import com.jobexecutor.api.repository.DlqEntryRepository;
import com.jobexecutor.api.security.TenantPrincipal;
import com.jobexecutor.common.model.DlqEntry;
import com.jobexecutor.common.model.enums.DlqStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DlqService {

    private final DlqEntryRepository dlqEntryRepository;
    private final JobService jobService;

    public DlqService(DlqEntryRepository dlqEntryRepository, JobService jobService) {
        this.dlqEntryRepository = dlqEntryRepository;
        this.jobService = jobService;
    }

    @Transactional(readOnly = true)
    public PagedResponse<DlqEntryResponse> listPending(TenantPrincipal principal, int limit) {
        UUID tenantId = principal.tenantId();
        Slice<DlqEntry> slice = dlqEntryRepository.findByTenantIdAndDlqStatus(
                tenantId, DlqStatus.PENDING_REVIEW, PageRequest.of(0, limit + 1));

        List<DlqEntry> entries = slice.getContent();
        boolean hasMore = entries.size() > limit;
        if (hasMore) {
            entries = entries.subList(0, limit);
        }

        List<DlqEntryResponse> items = entries.stream()
                .map(DlqEntryResponse::from)
                .toList();

        return new PagedResponse<>(items, limit, hasMore, null);
    }

    @Transactional
    public JobResponse replay(TenantPrincipal principal, UUID jobId, ReplayDlqRequest request) {
        DlqEntry entry = dlqEntryRepository.findByJobIdAndTenantId(jobId, principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DLQ entry not found"));

        if (entry.getDlqStatus() != DlqStatus.PENDING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Entry already " + entry.getDlqStatus());
        }

        var opts = new com.jobexecutor.api.dto.request.JobOptions(
                null,
                request.scheduledAt() != null ? request.scheduledAt() : Instant.now(),
                request.maxAttempts(),
                null,
                null
        );

        @SuppressWarnings("unchecked")
        var submitRequest = new SubmitJobRequest(
                entry.getJobType(),
                (java.util.Map<String, Object>) entry.getPayload(),
                opts
        );

        entry.setDlqStatus(DlqStatus.REPLAYED);
        entry.setReplayedAt(Instant.now());
        dlqEntryRepository.save(entry);

        return jobService.submit(principal, null, submitRequest);
    }

    @Transactional
    public void discard(TenantPrincipal principal, UUID jobId, DiscardDlqRequest request) {
        DlqEntry entry = dlqEntryRepository.findByJobIdAndTenantId(jobId, principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DLQ entry not found"));

        if (entry.getDlqStatus() != DlqStatus.PENDING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Entry already " + entry.getDlqStatus());
        }

        entry.setDlqStatus(DlqStatus.DISCARDED);
        entry.setDiscardedAt(Instant.now());
        entry.setDiscardReason(request.reason());
        dlqEntryRepository.save(entry);
    }
}
