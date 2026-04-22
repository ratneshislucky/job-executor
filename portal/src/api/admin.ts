import axios from 'axios'
import { adminHeaders } from './client'
import type { AdminTenant } from '../types'

const api = axios.create({ baseURL: '/api' })

const TIER_PRESETS: Record<string, { quota: object; retry: object }> = {
  FREE: {
    quota: { rateLimitPerMin: 10, maxConcurrentJobs: 5, idempotencyTtlHours: 24 },
    retry: { maxAttempts: 3, baseDelayMs: 1000, maxDelayMs: 60000, backoffStrategy: 'EXPONENTIAL', jitterEnabled: true },
  },
  PRO: {
    quota: { rateLimitPerMin: 500, maxConcurrentJobs: 50, idempotencyTtlHours: 24 },
    retry: { maxAttempts: 5, baseDelayMs: 1000, maxDelayMs: 300000, backoffStrategy: 'EXPONENTIAL', jitterEnabled: true },
  },
  ENTERPRISE: {
    quota: { rateLimitPerMin: 5000, maxConcurrentJobs: 500, idempotencyTtlHours: 48 },
    retry: { maxAttempts: 10, baseDelayMs: 500, maxDelayMs: 600000, backoffStrategy: 'EXPONENTIAL', jitterEnabled: true },
  },
}

function toSlug(name: string): string {
  return name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
}

export async function listAdminTenants(secret: string): Promise<AdminTenant[]> {
  const res = await api.get('/admin/tenants', { headers: adminHeaders(secret) })
  return res.data.data.tenants ?? res.data.data
}

export async function createAdminTenant(secret: string, body: { name: string; tier: string }): Promise<AdminTenant> {
  const preset = TIER_PRESETS[body.tier] ?? TIER_PRESETS.FREE
  const res = await api.post('/admin/tenants', {
    name: body.name,
    slug: toSlug(body.name),
    ...preset,
  }, { headers: adminHeaders(secret) })
  return res.data.data
}

export async function getAdminTenant(secret: string, tenantId: string): Promise<AdminTenant> {
  const res = await api.get(`/admin/tenants/${tenantId}`, { headers: adminHeaders(secret) })
  return res.data.data
}

export async function createAdminApiKey(secret: string, tenantId: string, description: string): Promise<{ rawKey: string; keyId: string }> {
  const res = await api.post(`/admin/tenants/${tenantId}/api-keys`, { description }, { headers: adminHeaders(secret) })
  return res.data.data
}

export async function deactivateTenant(secret: string, tenantId: string): Promise<void> {
  await api.delete(`/admin/tenants/${tenantId}`, { headers: adminHeaders(secret) })
}
