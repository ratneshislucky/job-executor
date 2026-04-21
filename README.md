# Job Executor Platform

A multi-tenant distributed job queue built on Spring Boot, Kafka, Postgres, and Redis. Tenants submit jobs via a REST API; jobs are durably persisted, fanned out to per-tenant Kafka topics, executed by horizontally-scalable workers with automatic retry, and observed through a React portal backed by Prometheus.

---

## Design Choices & Tradeoffs

### Transactional Outbox over direct Kafka publish

**Choice:** Jobs are written to Postgres and a `job_outbox` table in a single transaction. A background poller then publishes to Kafka.

**Why:** Direct Kafka publish inside a database transaction is unsafe — the transaction can commit but the Kafka send can fail (or vice versa), leaving the system inconsistent. The outbox guarantees atomicity with no distributed transaction coordinator.

**Tradeoff:** Introduces up to ~2 s of latency between submission and Kafka availability. Acceptable for async job queues; not suitable for sub-second SLAs.

---

### Per-tenant Kafka topics

**Choice:** Each tenant gets its own `jobs.{tenantId}` topic (12 partitions) and `jobs.dlq.{tenantId}` topic (3 partitions).

**Why:** Tenant isolation — a noisy tenant cannot starve others at the Kafka consumer layer. Partition count controls the max parallelism for that tenant independently. DLQ is also isolated so replaying one tenant's failures doesn't mix with another's.

**Tradeoff:** Topic proliferation at large tenant counts. Kafka supports thousands of topics, but at very high tenant counts (10k+) this may require tuning broker configs. An alternative would be a shared topic with tenant ID as a message key, but that sacrifices isolation.

---

### Redis lease for exclusive execution

**Choice:** Before executing a job, the worker acquires a Redis `SET NX PX 30000` lock keyed on job ID.

**Why:** Kafka's at-least-once delivery guarantee means the same message can be delivered twice (rebalance, broker retry). Without a lock, two workers could execute the same job concurrently, causing duplicate side effects.

**Tradeoff:** Redis is a dependency on the critical execution path. If Redis is unavailable, workers cannot acquire leases and will drop messages (they skip rather than block). This is an intentional safety choice — duplicate execution is worse than delayed execution.

---

### Retry policy snapshotted at submission time

**Choice:** When a job is created, the tenant's current retry config (backoff strategy, delays, max attempts) is copied onto the `jobs` row.

**Why:** Tenants can change their retry config at any time. Without snapshotting, a config change mid-flight could alter the retry behavior of already-running jobs unpredictably.

**Tradeoff:** Retry config changes don't take effect for jobs already in the queue. Only newly submitted jobs pick up updated settings.

---

### Reconciler as a separate service

**Choice:** Outbox polling, job promotion, and quota correction run in a dedicated `reconciler` service rather than inside job-api or job-worker.

**Why:** Separation of concerns — the reconciler can be scaled, restarted, and monitored independently. Job-api stays stateless and horizontally scalable. Workers stay focused on execution.

**Tradeoff:** An extra service to deploy and monitor. The reconciler is currently unhealthy in the default docker-compose setup (it depends on job-api being fully ready, which has a timing sensitivity on cold start).

---

### Idempotency via Redis + Postgres fallback

**Choice:** Idempotency keys are cached in Redis with a tenant-configured TTL. Postgres is the fallback if the key has aged out of cache.

**Why:** Redis lookups are O(1) and don't hit the database on the hot path. Postgres guarantees durability beyond the cache TTL.

**Tradeoff:** If a client submits the same job twice and the Redis TTL has expired but the job is still in Postgres, the second submission will hit the database (one extra query). This is a deliberate cost — correctness over speed.

---

### Internal callback architecture (worker → api)

**Choice:** Workers call back to the job-api over HTTP (`/internal/jobs/{id}/running|completed|retry|dead`) rather than writing directly to the database.

**Why:** Keeps all state transition logic in one place (job-api), making it easy to enforce invariants, record events, and update metrics. Workers remain stateless with respect to job state.

**Tradeoff:** Adds HTTP round-trip latency to every job execution. Also couples worker availability to job-api availability. Mitigated by the internal secret auth and the fact that job-api runs as a healthy, load-balanced service.

---

## Tests

### job-api

| Test Class | Coverage |
|---|---|
| `JobControllerTest` | Submit, get, list, cancel jobs; idempotency; pagination; status filters |
| `JobServiceTest` | Submission logic, retry config snapshot, cancellation, idempotency service interaction |
| `InternalJobCallbackServiceTest` | All state transitions: RUNNING, COMPLETED, RETRY, DEAD |
| `RateLimitServiceTest` | Sliding-window rate limit Lua script; allow/reject behaviour |
| `TenantProvisioningServiceTest` | Tenant creation, quota/retry config defaults, topic provisioning |
| `ApiKeyManagementServiceTest` | Key generation, bcrypt hashing, prefix lookup, expiration |
| `AdminAuthFilterTest` | Admin secret validation |
| `ApiKeyAuthFilterTest` | Bearer token extraction and verification |
| `InternalAuthFilterTest` | Internal secret header validation |

### job-worker

| Test Class | Coverage |
|---|---|
| `LeaseManagerTest` | SET NX acquisition, release Lua script, idempotent release |
| `LeaseRenewerTest` | Background renewal, failure detection when lease lost |
| `RetryPolicyEvaluatorTest` | Exponential/linear/fixed backoff; jitter within bounds; max delay cap |

### Running tests

```bash
# All modules
mvn test

# Single module
mvn test -pl job-api
mvn test -pl job-worker
```

---

## Worker Auto-Scaling

Workers scale horizontally by adding more replicas. Kafka's consumer group protocol distributes partitions automatically.

### Partition-based scaling limit

Each tenant topic has **12 partitions** by default. The maximum useful number of worker replicas is equal to the total number of partitions across all tenant topics. Beyond that, extra replicas sit idle (no partition assignment).

```
max_effective_replicas = sum(partitions across all job topics)
```

### Scaling with Docker Compose

```bash
docker compose up --scale job-worker=4
```

Each replica joins the `job-workers` consumer group. Kafka triggers a rebalance and distributes partitions across replicas.

### Scaling with Kubernetes

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: job-worker
spec:
  replicas: 4          # increase to scale out
  template:
    spec:
      containers:
        - name: job-worker
          image: job-executor-platform-job-worker
          env:
            - name: KAFKA_CONSUMER_CONCURRENCY
              value: "4"   # threads per replica (inner concurrency)
```

Two knobs control throughput:
- **Replicas** — number of JVM processes (each gets a partition subset)
- `KAFKA_CONSUMER_CONCURRENCY` — threads within one replica (default 4)

Total concurrent job slots = `replicas × concurrency`.

### Metrics-driven auto-scaling

Use the `jobs_pending` gauge from Prometheus as a scaling signal:

- Scale **out** when `jobs_pending > threshold` for N minutes
- Scale **in** when `jobs_pending ≈ 0` and `worker_job_executions_total` rate is low

Example Kubernetes HPA with KEDA:

```yaml
apiVersion: keda.sh/v1alpha1
kind: ScaledObject
metadata:
  name: job-worker-scaler
spec:
  scaleTargetRef:
    name: job-worker
  minReplicaCount: 1
  maxReplicaCount: 20
  triggers:
    - type: prometheus
      metadata:
        serverAddress: http://prometheus:9090
        metricName: jobs_pending
        threshold: "50"         # scale out when >50 pending jobs
        query: jobs_pending
```

### Lease safety during scale events

The Redis lease (`job:lease:{jobId}`, 30 s TTL) prevents duplicate execution during Kafka rebalances that occur when replicas are added or removed. A job mid-execution holds its lease until completion; new replicas will simply not acquire it.
