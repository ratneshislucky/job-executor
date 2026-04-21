CREATE TABLE tenant_quota_config (
    tenant_id             UUID PRIMARY KEY REFERENCES tenants (id) ON DELETE CASCADE,
    rate_limit_per_min    INT NOT NULL DEFAULT 100,
    max_concurrent_jobs   INT NOT NULL DEFAULT 10,
    idempotency_ttl_hours INT NOT NULL DEFAULT 24,
    kafka_job_topic       VARCHAR(255) NOT NULL,
    kafka_dlq_topic       VARCHAR(255) NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TRIGGER trg_tenant_quota_config_updated_at
    BEFORE UPDATE ON tenant_quota_config
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
