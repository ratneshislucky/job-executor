package com.jobexecutor.api.repository;

import com.jobexecutor.common.model.JobRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobRunRepository extends JpaRepository<JobRun, UUID> {

    List<JobRun> findByJobIdOrderByAttemptNumberAsc(UUID jobId);

    Optional<JobRun> findFirstByJobIdOrderByAttemptNumberDesc(UUID jobId);
}
