import axios from 'axios'

const prom = axios.create({ baseURL: '/prometheus' })

export interface InstantSample {
  metric: Record<string, string>
  value: [number, string]
}

export interface RangeSample {
  metric: Record<string, string>
  values: Array<[number, string]>
}

async function query(expr: string): Promise<InstantSample[]> {
  const res = await prom.get('/api/v1/query', { params: { query: expr } })
  return res.data?.data?.result ?? []
}

async function queryRange(expr: string, start: number, end: number, step: string): Promise<RangeSample[]> {
  const res = await prom.get('/api/v1/query_range', { params: { query: expr, start, end, step } })
  return res.data?.data?.result ?? []
}

function scalar(samples: InstantSample[]): number {
  const v = samples[0]?.value[1]
  return v ? parseFloat(v) : 0
}

function sumByLabel(samples: InstantSample[], label: string): Record<string, number> {
  const out: Record<string, number> = {}
  for (const s of samples) {
    const key = s.metric[label] ?? 'unknown'
    out[key] = (out[key] ?? 0) + parseFloat(s.value[1] ?? '0')
  }
  return out
}

export async function fetchSummary() {
  const [submitted, completed, dead, retried, pending, running, dlq] = await Promise.all([
    query('jobs_submitted').then(scalar),
    query('jobs_completed').then(scalar),
    query('jobs_dead').then(scalar),
    query('sum(jobs_retried_total)').then(scalar),
    query('jobs_pending').then(scalar),
    query('jobs_running').then(scalar),
    query('jobs_dlq_pending_review').then(scalar),
  ])
  return { submitted, completed, dead, retried, pending, running, dlq }
}

export async function fetchThroughputSeries(lookbackSeconds = 3600) {
  const now = Math.floor(Date.now() / 1000)
  const start = now - lookbackSeconds
  const step = lookbackSeconds <= 3600 ? '2m' : '5m'

  const [submitted, completed, dead] = await Promise.all([
    queryRange('jobs_submitted', start, now, step),
    queryRange('jobs_completed', start, now, step),
    queryRange('jobs_dead', start, now, step),
  ])

  function toPoints(samples: RangeSample[]): Array<[number, number]> {
    return (samples[0]?.values ?? []).map(([t, v]) => [t, parseFloat(v)])
  }

  return {
    submitted: toPoints(submitted),
    completed: toPoints(completed),
    dead: toPoints(dead),
  }
}

export async function fetchJobTypeBreakdown() {
  const samples = await query('sum by (job_type) (increase(jobs_submitted[24h]))')
  return sumByLabel(samples, 'job_type')
}

export async function fetchProcessingTime() {
  const [p50, p95] = await Promise.all([
    query('histogram_quantile(0.5, sum by (job_type, le) (rate(worker_job_duration_seconds_bucket[5m])))'),
    query('histogram_quantile(0.95, sum by (job_type, le) (rate(worker_job_duration_seconds_bucket[5m])))'),
  ])
  const types = [...new Set([...p50, ...p95].map(s => s.metric['job_type'] ?? 'unknown'))]
  return types.map(t => ({
    jobType: t,
    p50: parseFloat(p50.find(s => s.metric['job_type'] === t)?.value[1] ?? '0') * 1000,
    p95: parseFloat(p95.find(s => s.metric['job_type'] === t)?.value[1] ?? '0') * 1000,
  }))
}

export async function fetchWorkerOutcomes() {
  const samples = await query('sum by (outcome) (increase(worker_job_executions_total[1h]))')
  return sumByLabel(samples, 'outcome')
}
