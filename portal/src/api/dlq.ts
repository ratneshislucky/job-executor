import client from './client'
import type { DlqEntry, PagedResponse } from '../types'

export async function listDlq(params: { limit?: number; cursor?: string } = {}): Promise<PagedResponse<DlqEntry>> {
  const res = await client.get('/dlq', { params })
  return res.data.data
}

// jobId is the original job's ID (not a separate dlq ID)
export async function replayDlq(jobId: string, options?: { maxAttempts?: number; scheduledAt?: string }): Promise<{ jobId: string }> {
  const res = await client.post(`/dlq/${jobId}/replay`, options || {})
  return res.data.data
}

export async function discardDlq(jobId: string, reason: string): Promise<void> {
  await client.post(`/dlq/${jobId}/discard`, { reason })
}
