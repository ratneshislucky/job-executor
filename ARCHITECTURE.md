# Architecture

## System Overview

Job Executor Platform is a multi-tenant distributed job queue. Tenants submit jobs via a REST API; jobs are durably persisted, published to per-tenant Kafka topics, executed by a pool of workers, and monitored end-to-end through Prometheus and a React portal.

```
                          ┌──────────────┐
                          │    Portal    │  :3000
                          │  (React/TS)  │
                          └──────┬───────┘
                                 │ /api  /prometheus
                    ┌────────────▼─────────────┐
                    │          job-api          │  :8080
                    │  (Spring Boot 3 / Java 21)│
                    └──┬──────────┬─────────────┘
                       │          │
              ┌────────▼──┐  ┌────▼────────────────┐
              │ PostgreSQL │  │       Redis          │
              │    :5432   │  │       :6379          │
              └────────────┘  └─────────────────────┘
                       │
              ┌────────▼────────┐
              │   job_outbox    │  (transactional outbox)
              └────────┬────────┘
                       │  OutboxPoller (reconciler)
                       ▼
              ┌─────────────────┐
              │      Kafka      │  :9092
              │  jobs.{tenantId}│
              └────────┬────────┘
                       │
              ┌────────▼────────────────┐
              │       job-worker        │  :8081
              │  (Spring Boot / Java 21)│
              └────────┬────────────────┘
                       │ callbacks
              ┌────────▼──────────┐
              │  /internal/jobs/* │  (job-api)
              └───────────────────┘

              ┌───────────────────┐
              │    reconciler     │  :8082
              │  OutboxPoller     │
              │  ScheduledPromoter│
              │  QuotaReconciler  │
              └───────────────────┘

              ┌───────────────────┐
              │    Prometheus     │  :9090
              │  scrapes all three│
              │  Spring services  │
              └───────────────────┘
```

---

## Tenants

A **tenant** is the top-level isolation boundary. Every resource — jobs, API keys, Kafka topics, rate limits, retry policies — is scoped to a tenant.

### Provisioning

Admin calls `POST /admin/tenants` (authenticated with `X-Admin-Secret`).

`TenantProvisioningService` creates:

1. `tenants` row — name, slug, active flag
2. `tenant_quota_config` — rate limit, max concurrency, idempotency TTL
3. `tenant_retry_config` — backoff defaults (strategy, base/max delay, jitter, max attempts)

Items 1–3 are written in a single DB transaction. After commit, `TopicProvisioner` asynchronously creates two Kafka topics — `jobs.{tenantId}` (12 partitions) and `jobs.dlq.{tenantId}` (3 partitions). Topic creation is not atomic with the DB write; if it fails the tenant still exists and topics can be created manually.

Tier presets applied by the portal admin UI:

| Tier       | req/min | Concurrency | Max Attempts |
|------------|---------|-------------|--------------|
| FREE       | 10      | 5           | 3            |
| PRO        | 500     | 50          | 5            |
| ENTERPRISE | 5 000   | 500         | 10           |

### Authentication

Tenants authenticate with API keys.

- Keys are stored bcrypt-hashed. Only a 12-char prefix is stored in plaintext for fast DB lookup.
- `ApiKeyAuthFilter` extracts `Authorization: Bearer <key>`, looks up by prefix, verifies bcrypt hash.
- On success: `TenantPrincipal(tenantId, slug)` is set in the `SecurityContext`.

Three auth schemes share the filter chain:

| Header              | Role       | Routes              |
|---------------------|------------|---------------------|
| `Authorization: Bearer` | ROLE_TENANT   | `/jobs`, `/tenant`, `/dlq` |
| `X-Admin-Secret`    | ROLE_ADMIN | `/admin/**`         |
| `X-Internal-Secret` | ROLE_INTERNAL | `/internal/jobs/**` |

---

## Jobs

### Submission

`POST /jobs` triggers `JobService.submit()`:

1. **Rate limit check** — sliding-window counter in Redis (`rl:{tenantId}:{epochMinute}`)
2. **Idempotency** — if `Idempotency-Key` header present, look up in Redis (fast) or Postgres (fallback); return existing job if found
3. **Persistence** — `jobs` row (status=PENDING) + `job_outbox` row created in a single transaction
4. **Retry config snapshot** — tenant defaults are copied onto the job at submission time so later config changes don't affect in-flight jobs

### Status Machine

```
  PENDING ──► RUNNING ──► COMPLETED
                 │
                 ├──► PENDING  (retry delay, attempts remaining)
                 │
                 ├──► FAILED   (terminal, reserved / unused in current impl)
                 │
                 └──► DEAD     (retries exhausted → DLQ)

  PENDING ──► CANCELLED
```

| Transition         | Trigger                                                  |
|--------------------|----------------------------------------------------------|
| PENDING → RUNNING  | Reconciler promotes job onto Kafka; worker acquires lease |
| RUNNING → COMPLETED| Worker handler succeeds; callback to `/internal/jobs/{id}/completed` |
| RUNNING → PENDING  | Handler fails, retries remain; `next_attempt_at` set      |
| RUNNING → DEAD     | Handler fails, retries exhausted; sent to DLQ Kafka topic |
| PENDING → CANCELLED| Client calls `DELETE /jobs/{id}`                         |

> `FAILED` is a valid DB enum value but no current code path transitions a job to it. It exists as a reserved state for future use (e.g. non-retriable error class).

### Retry & Backoff

`RetryPolicyEvaluator` computes the next attempt delay:

| Strategy    | Formula                                   |
|-------------|-------------------------------------------|
| EXPONENTIAL | `baseDelayMs × 2^(attemptsMade − 1)`      |
| LINEAR      | `baseDelayMs × attemptsMade`              |
| FIXED       | `baseDelayMs`                             |

All strategies cap at `maxDelayMs`. If `jitterEnabled=true`, up to 25% random jitter is added to prevent thundering herd.

### Data Model (key tables)

```
tenants
  └── tenant_quota_config   (1:1)
  └── tenant_retry_config   (1:1)
  └── api_keys              (1:N)
  └── jobs                  (1:N)
        └── job_runs        (1:N)   — one row per attempt
        └── job_events      (1:N)   — audit trail
        └── job_outbox      (1:1)   — transactional outbox entry
        └── dlq_entries     (0:1)   — present when DEAD
```

---

## Transactional Outbox

The Outbox pattern decouples the database write from the Kafka publish:

1. `job_outbox` row is created in the same transaction as the `jobs` row.
2. If the API crashes before publishing, the row remains unpublished.
3. `OutboxPoller` (reconciler, every 2 s) queries `published_at IS NULL AND fail_count < 5` with `SKIP LOCKED`, publishes to Kafka, marks `published_at`.
4. On publish failure, `fail_count` increments (gives up at 5).

This guarantees **at-least-once delivery** to Kafka without distributed transactions.

---

## Kafka

### Topic Layout

| Topic                  | Partitions | Consumer Group  | Purpose                  |
|------------------------|-----------|-----------------|--------------------------|
| `jobs.{tenantId}`      | 12        | `job-workers`   | Live job messages        |
| `jobs.dlq.{tenantId}`  | 3         | —               | Dead-letter queue        |

Partitions default to 12 per tenant. Increasing partitions allows proportional horizontal scaling of workers without code changes.

### Message Schema (`JobMessage`)

```
jobId, tenantId, jobType, payload, priority (1–10),
attemptNumber, maxAttempts,
baseDelayMs, maxDelayMs, backoffStrategy, jitterEnabled,
scheduledAt, traceContext, producedAt, schemaVersion=1
```

---

## Workers

### Execution Flow

```
Kafka consumer receives JobMessage
        │
        ▼
Acquire Redis lease  SET NX PX 30000  key=job:lease:{jobId}
        │ (fail → skip, duplicate delivery)
        ▼
Callback → POST /internal/jobs/{id}/running
        │ (409 → job already terminal, skip stale message)
        ▼
LeaseRenewer thread starts (renews every 10 s)
        │
        ▼
HandlerRegistry.lookup(jobType).execute(JobContext)
        │
   ┌────┴────┐
SUCCESS    FAILURE
   │           │
   ▼           ▼
/completed   retries remain?
              ├─ yes → /retry  (sets next_attempt_at)
              └─ no  → /dead + publish to DLQ topic
```

### Concurrency & Isolation

- Multiple worker replicas consume from the same consumer group.
- Kafka partition assignment distributes load across replicas.
- The Redis lease (`SET NX`) prevents two workers from executing the same job even after a rebalance or duplicate delivery.
- Lease is held for 30 s; `LeaseRenewer` renews every 10 s. If the worker crashes, the lease expires and the reconciler can re-queue the job.

---

## Reconciler

Three scheduled tasks run in the reconciler service:

### OutboxPoller (every 2 s)
Publishes any `job_outbox` rows that the API didn't get to publish (crash recovery).

### ScheduledJobPromoter (every 1 s)
Queries jobs where:
- `status = PENDING`
- `scheduled_at <= now()`
- `next_attempt_at IS NULL OR next_attempt_at <= now()`

Publishes a new `JobMessage` to Kafka with an incremented `attemptNumber` and transitions the job to RUNNING. This handles both first-time scheduling and retry re-queuing.

### QuotaReconciler (every 60 s)
Counts RUNNING jobs per tenant in Postgres. Compares against the Redis concurrency counter (`quota:{tenantId}:concurrency`). Corrects any drift caused by workers that crashed without decrementing the counter.

---

## Redis

| Key Pattern                       | Type   | TTL               | Purpose                              |
|-----------------------------------|--------|-------------------|--------------------------------------|
| `job:lease:{jobId}`               | String | 30 s (renewed)    | Exclusive execution lock             |
| `rl:{tenantId}:{epochMinute}`     | ZSet   | 60 s              | Sliding-window rate limit            |
| `quota:{tenantId}:concurrency`    | String | None              | Running job count (drift-corrected)  |
| `idem:{tenantId}:{idempotencyKey}`| String | Tenant-configured | Idempotency key → job ID cache       |

Rate limiting uses a Lua script for atomic check-and-increment on the sorted set.

---

## Prometheus & Observability

Prometheus scrapes all three services on their `/actuator/prometheus` endpoints.

### Metrics

| Metric                          | Type      | Labels        | Where       |
|---------------------------------|-----------|---------------|-------------|
| `jobs_submitted_total`          | Counter   | job_type      | job-api     |
| `jobs_completed_total`          | Counter   | job_type      | job-api     |
| `jobs_retried_total`            | Counter   | job_type      | job-api     |
| `jobs_dead_total`               | Counter   | job_type      | job-api     |
| `jobs_e2e_duration_seconds`     | Timer     | job_type      | job-api     |
| `jobs_pending`                  | Gauge     | —             | job-api     |
| `jobs_running`                  | Gauge     | —             | job-api     |
| `jobs_dlq_pending_review`       | Gauge     | —             | job-api     |
| `worker_job_duration_seconds`   | Histogram | job_type, outcome | job-worker |
| `worker_job_executions_total`   | Counter   | job_type, outcome | job-worker |
| `worker_lease_skipped_total`    | Counter   | —             | job-worker  |
| `worker_terminal_state_skipped_total` | Counter | —        | job-worker  |
| `worker_dlq_sent_total`         | Counter   | job_type      | job-worker  |

The portal dashboard queries Prometheus directly for throughput charts, job-type breakdowns, and worker execution latency percentiles (p50, p95).

---

## Portal

React + TypeScript SPA served by Nginx on port 3000. Nginx proxies:
- `/api/*` → `job-api:8080`
- `/prometheus/*` → `prometheus:9090`

Key pages: Login, Dashboard (metrics), Jobs list, Job detail (runs + events), DLQ management, API Keys, Admin (tenant creation).
