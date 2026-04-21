# Runbook

## Prerequisites

- Docker 24+ with Compose v2

---

## Start the stack

```bash
mvn clean package -DskipTests
docker compose up -d
```

Wait ~60 s for health checks. Verify:

```bash
docker compose ps
```

## Stop

```bash
docker compose down          # keeps data
docker compose down -v       # wipes volumes
```

---

## Service URLs

| Service    | URL                   |
|------------|-----------------------|
| Portal UI  | http://localhost:3000 |
| Job API    | http://localhost:8080 |
| Prometheus | http://localhost:9090 |

---

## Quick start: create a tenant + API key

```bash
# Create tenant
curl -s -X POST http://localhost:8080/admin/tenants \
  -H "X-Admin-Secret: supersecret" \
  -H "Content-Type: application/json" \
  -d '{"name":"Acme","slug":"acme","rateLimitPerMin":500,"maxConcurrentJobs":50,
       "idempotencyTtlHours":24,"maxAttempts":5,"baseDelayMs":1000,
       "maxDelayMs":300000,"backoffStrategy":"EXPONENTIAL","jitterEnabled":true}' | jq .

# Create API key (copy the returned `key` — it won't be shown again)
curl -s -X POST http://localhost:8080/admin/tenants/{tenantId}/api-keys \
  -H "X-Admin-Secret: supersecret" \
  -H "Content-Type: application/json" \
  -d '{"description":"dev key"}' | jq .
```

---

## Submit and check a job

```bash
export API_KEY="jep_..."

curl -s -X POST http://localhost:8080/jobs \
  -H "Authorization: Bearer $API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"type":"email.send","payload":{"to":"user@example.com","subject":"Hi","body":"Test"}}' | jq .

curl -s http://localhost:8080/jobs/{jobId} -H "Authorization: Bearer $API_KEY" | jq .
```

---

## Scale workers

```bash
docker compose up --scale job-worker=4 -d
```

---

## Logs

```bash
docker compose logs -f job-worker
docker compose logs -f reconciler
```

---

## Troubleshooting

**reconciler unhealthy on startup** — timing issue on cold start, just restart it:
```bash
docker compose restart reconciler
```

**Job stuck in RUNNING** — no automatic recovery. Reset it manually then the reconciler picks it up within ~1 s:
```bash
docker exec job-executor-platform-postgres-1 \
  psql -U jobexecutor -d jobexecutor \
  -c "UPDATE jobs SET status='PENDING', next_attempt_at=NOW() WHERE id='{jobId}' AND status='RUNNING';"
```

**Rate limited (429)** — wait up to 60 s for the window to roll over, or raise the tenant's `rateLimitPerMin` via the admin API.

**Kafka topic missing after tenant creation** — topic provisioning is async; wait 5–10 s. If still missing:
```bash
docker exec job-executor-platform-kafka-1 \
  kafka-topics --bootstrap-server localhost:9092 \
  --create --topic jobs.{tenantId} --partitions 12 --replication-factor 1
```


## Useful DB queries

```sql
SELECT status, COUNT(*) FROM jobs GROUP BY status;

SELECT id, job_type, updated_at, attempts_made FROM jobs
WHERE status = 'RUNNING' AND updated_at < NOW() - INTERVAL '5 minutes';
```
PreparedStatementCallback; bad SQL grammar [UPDATE job_outbox SET published_at = ? WHERE id = ?]