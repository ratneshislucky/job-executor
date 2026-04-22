import client from './client'
import type { Job, JobRun, JobEvent, PagedResponse } from '../types'

export interface JobListParams {
  status?: string
  type?: string
  limit?: number
  cursor?: string
}

export async function listJobs(params: JobListParams = {}): Promise<PagedResponse<Job>> {
  const res = await client.get('/jobs', { params })
  return res.data.data
}

export async function getJob(jobId: string): Promise<Job> {
  const res = await client.get(`/jobs/${jobId}`)
  return res.data.data
}

export async function submitJob(body: {
  type: string
  payload: Record<string, unknown>
  options?: {
    priority?: number
    scheduledAt?: string
    maxAttempts?: number
    retryPolicy?: { baseDelayMs: number; maxDelayMs: number; backoff: string; jitter: boolean }
    metadata?: Record<string, string>
  }
}, idempotencyKey: string): Promise<Job> {
  const res = await client.post('/jobs', body, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return res.data.data
}

export async function cancelJob(jobId: string): Promise<void> {
  await client.delete(`/jobs/${jobId}`)
}

export async function getJobRuns(jobId: string): Promise<JobRun[]> {
  const res = await client.get(`/jobs/${jobId}/runs`)
  return res.data.data
}

export async function getJobEvents(jobId: string): Promise<JobEvent[]> {
  const res = await client.get(`/jobs/${jobId}/events`)
  return res.data.data
}
