CREATE TABLE job_outbox (
    id           BIGINT      PRIMARY KEY GENERATED ALWAYS AS IDENTITY,
    job_id       UUID        NOT NULL,
    tenant_id    UUID        NOT NULL,
    kafka_topic  VARCHAR(255) NOT NULL,
    kafka_key    VARCHAR(255) NOT NULL,
    payload      JSONB       NOT NULL,
    published_at TIMESTAMPTZ,
    fail_count   INT         NOT NULL DEFAULT 0,
    last_error   TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_job_outbox_pending ON job_outbox (created_at)
    WHERE published_at IS NULL;
