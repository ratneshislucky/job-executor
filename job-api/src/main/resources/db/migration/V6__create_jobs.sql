CREATE TABLE jobs (
    id               UUID        NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    tenant_id        UUID        NOT NULL,
    idempotency_key  VARCHAR(255),
    job_type         VARCHAR(128) NOT NULL,
    payload          JSONB       NOT NULL DEFAULT '{}',
    metadata         JSONB,
    scheduled_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    priority         SMALLINT    NOT NULL DEFAULT 5 CHECK (priority BETWEEN 1 AND 10),
    max_attempts     SMALLINT    NOT NULL DEFAULT 5,
    base_delay_ms    BIGINT      NOT NULL DEFAULT 1000,
    max_delay_ms     BIGINT      NOT NULL DEFAULT 300000,
    backoff_strategy VARCHAR(20) NOT NULL DEFAULT 'EXPONENTIAL'
                         CHECK (backoff_strategy IN ('EXPONENTIAL', 'LINEAR', 'FIXED')),
    jitter_enabled   BOOLEAN     NOT NULL DEFAULT TRUE,
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                         CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'DEAD', 'CANCELLED')),
    attempts_made    SMALLINT    NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ,
    trace_context    JSONB,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX idx_jobs_idempotency ON jobs (tenant_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX idx_jobs_tenant_status ON jobs (tenant_id, status, scheduled_at);
CREATE INDEX idx_jobs_next_attempt   ON jobs (next_attempt_at) WHERE status = 'PENDING';

CREATE TRIGGER trg_jobs_updated_at
    BEFORE UPDATE ON jobs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
