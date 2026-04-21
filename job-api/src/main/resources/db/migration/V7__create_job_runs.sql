CREATE TABLE job_runs (
    id               UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id           UUID        NOT NULL,
    tenant_id        UUID        NOT NULL,
    attempt_number   SMALLINT    NOT NULL,
    worker_id        VARCHAR(255),
    outcome          VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
                         CHECK (outcome IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'LEASE_EXPIRED')),
    started_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at      TIMESTAMPTZ,
    duration_ms      INT,
    result           JSONB,
    error_message    TEXT,
    error_detail     JSONB,
    lease_expires_at TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (job_id, attempt_number)
);

CREATE INDEX idx_job_runs_job_id    ON job_runs (job_id, attempt_number DESC);
CREATE INDEX idx_job_runs_tenant_id ON job_runs (tenant_id);
CREATE INDEX idx_job_runs_lease     ON job_runs (lease_expires_at) WHERE outcome = 'RUNNING';
