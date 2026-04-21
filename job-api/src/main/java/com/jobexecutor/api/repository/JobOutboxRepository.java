package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.JobOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface JobOutboxRepository extends JpaRepository<JobOutbox, Long> {

    @Query(value = """
            SELECT * FROM job_outbox
            WHERE published_at IS NULL AND fail_count < 10
            ORDER BY created_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<JobOutbox> findPendingForUpdate(@Param("limit") int limit);

    @org.springframework.data.jpa.repository.Modifying
    @Query("DELETE FROM JobOutbox o WHERE o.publishedAt IS NOT NULL AND o.publishedAt < :cutoff")
    void deletePublishedBefore(@Param("cutoff") java.time.Instant cutoff);

    @org.springframework.data.jpa.repository.Modifying
    @Query("DELETE FROM JobOutbox o WHERE o.failCount >= :maxFails")
    void deleteDeadEntries(@Param("maxFails") int maxFails);
}
