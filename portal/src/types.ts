export type JobStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'DEAD' | 'CANCELLED'

export interface Job {
  jobId: string
  tenantId: string
  type: string
  status: JobStatus
  priority: number
  scheduledAt: string | null
  attemptsMade: number
  maxAttempts: number
  nextAttemptAt: string | null
  payload: Record<string, unknown>
  metadata: Record<string, string> | null
  createdAt: string
  updatedAt: string
  latestRun?: JobRun
}

export interface JobRun {
  runId: string
  attemptNumber: number
  workerId: string
  outcome: string
  startedAt: string
  finishedAt: string | null
  durationMs: number | null
  result: Record<string, unknown> | null
  errorMessage: string | null
}

export interface JobEvent {
  eventType: string
  fromStatus: string | null
  toStatus: string
  workerId: string | null
  attempt: number
  payload: Record<string, unknown>
  occurredAt: string
}

export interface DlqEntry {
  jobId: string
  tenantId: string
  jobType: string
  payload: Record<string, unknown>
  totalAttempts: number
  finalError: string
  dlqStatus: string
  createdAt: string
  updatedAt: string
}

export interface ApiKey {
  keyId: string
  keyPrefix: string
  description: string
  isActive: boolean
  lastUsedAt: string | null
  expiresAt: string | null
  createdAt: string
}

export interface TenantInfo {
  tenantId: string
  name: string
  slug: string
  quota: {
    rateLimitPerMin: number
    maxConcurrentJobs: number
    idempotencyTtlHours: number
    kafkaJobTopic: string
    kafkaDlqTopic: string
  }
  retry: {
    maxAttempts: number
    baseDelayMs: number
    maxDelayMs: number
    backoffStrategy: string
    jitterEnabled: boolean
  }
  createdAt: string
}

export interface AdminTenant {
  tenantId: string
  name: string
  slug: string
  isActive: boolean
  createdAt: string
}

export interface PagedResponse<T> {
  items: T[]
  limit: number
  hasMore: boolean
  nextCursor: string | null
}
