package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.Job;
import com.jobexecutor.common.model.enums.JobStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface JobRepository extends JpaRepository<Job, UUID> {

    Optional<Job> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<Job> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    boolean existsByIdAndTenantId(UUID id, UUID tenantId);

    long countByStatus(JobStatus status);

    Slice<Job> findByTenantIdAndStatus(UUID tenantId, JobStatus status, Pageable pageable);

    Slice<Job> findByTenantId(UUID tenantId, Pageable pageable);

    @Modifying
    @Query("UPDATE Job j SET j.status = :status, j.updatedAt = CURRENT_TIMESTAMP WHERE j.id = :id")
    int updateStatus(@Param("id") UUID id, @Param("status") JobStatus status);

    @Modifying
    @Query("UPDATE Job j SET j.status = :newStatus, j.updatedAt = CURRENT_TIMESTAMP WHERE j.id = :id AND j.status NOT IN :terminalStatuses")
    int markRunningIfEligible(@Param("id") UUID id, @Param("newStatus") JobStatus newStatus, @Param("terminalStatuses") Collection<JobStatus> terminalStatuses);

    @Modifying
    @Query("UPDATE Job j SET j.status = :status, j.nextAttemptAt = :nextAttemptAt, j.updatedAt = CURRENT_TIMESTAMP WHERE j.id = :id")
    int updateStatusAndNextAttemptAt(@Param("id") UUID id, @Param("status") JobStatus status, @Param("nextAttemptAt") Instant nextAttemptAt);

    @Modifying
    @Query("UPDATE Job j SET j.attemptsMade = j.attemptsMade + 1, j.updatedAt = CURRENT_TIMESTAMP WHERE j.id = :id")
    int incrementAttemptsMade(@Param("id") UUID id);
}
