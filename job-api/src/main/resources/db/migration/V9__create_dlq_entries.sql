CREATE TABLE dlq_entries (
    id             BIGINT       PRIMARY KEY GENERATED ALWAYS AS IDENTITY,
    job_id         UUID         NOT NULL UNIQUE,
    tenant_id      UUID         NOT NULL,
    job_type       VARCHAR(128) NOT NULL,
    payload        JSONB        NOT NULL,
    total_attempts INT          NOT NULL DEFAULT 0,
    final_error    TEXT,
    error_detail   JSONB,
    dlq_status     VARCHAR(20)  NOT NULL DEFAULT 'PENDING_REVIEW'
                       CHECK (dlq_status IN ('PENDING_REVIEW', 'REPLAYED', 'DISCARDED')),
    replayed_at    TIMESTAMPTZ,
    replayed_by    VARCHAR(255),
    new_job_id     UUID,
    discarded_at   TIMESTAMPTZ,
    discarded_by   VARCHAR(255),
    discard_reason TEXT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_dlq_tenant_status ON dlq_entries (tenant_id, dlq_status, created_at DESC);

CREATE TRIGGER trg_dlq_entries_updated_at
    BEFORE UPDATE ON dlq_entries
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
