package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.DlqEntry;
import com.jobexecutor.common.model.enums.DlqStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DlqEntryRepository extends JpaRepository<DlqEntry, UUID> {

    Slice<DlqEntry> findByTenantIdAndDlqStatus(UUID tenantId, DlqStatus status, Pageable pageable);

    Optional<DlqEntry> findByJobIdAndTenantId(UUID jobId, UUID tenantId);

    long countByTenantIdAndDlqStatus(UUID tenantId, DlqStatus status);

    long countByDlqStatus(DlqStatus status);
}
