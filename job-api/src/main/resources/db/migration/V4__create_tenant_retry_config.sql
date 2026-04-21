CREATE TABLE tenant_retry_config (
    tenant_id         UUID PRIMARY KEY REFERENCES tenants (id) ON DELETE CASCADE,
    max_attempts      INT      NOT NULL DEFAULT 5,
    base_delay_ms     BIGINT   NOT NULL DEFAULT 1000,
    max_delay_ms      BIGINT   NOT NULL DEFAULT 300000,
    backoff_strategy  VARCHAR(20) NOT NULL DEFAULT 'EXPONENTIAL'
                          CHECK (backoff_strategy IN ('EXPONENTIAL', 'LINEAR', 'FIXED')),
    jitter_enabled    BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TRIGGER trg_tenant_retry_config_updated_at
    BEFORE UPDATE ON tenant_retry_config
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
