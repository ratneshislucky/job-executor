-- V11: Job audit event log
-- Append-only; one row per state transition or notable system event.

CREATE TABLE job_events (
    id          UUID        NOT NULL DEFAULT gen_random_uuid(),
    job_id      UUID        NOT NULL,
    tenant_id   UUID        NOT NULL,
    event_type  VARCHAR(64) NOT NULL,   -- e.g. SUBMITTED, RUNNING, COMPLETED, RETRY_SCHEDULED, DEAD
    actor       VARCHAR(128),           -- workerId, 'system', or API key prefix
    detail      JSONB,                  -- arbitrary extra context (errorMessage, delayMs, etc.)
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT pk_job_events PRIMARY KEY (id)
);

CREATE INDEX idx_job_events_job_id       ON job_events (job_id, occurred_at DESC);
CREATE INDEX idx_job_events_tenant_id    ON job_events (tenant_id, occurred_at DESC);
