import client from './client'
import type { TenantInfo, ApiKey } from '../types'

export async function getTenant(): Promise<TenantInfo> {
  const res = await client.get('/tenant')
  return res.data.data
}

export async function listApiKeys(): Promise<ApiKey[]> {
  const res = await client.get('/tenant/api-keys')
  return res.data.data
}

export async function createApiKey(body: { description: string; scopes: string[]; expires_at?: string }): Promise<{ rawKey: string } & ApiKey> {
  const res = await client.post('/tenant/api-keys', body)
  return res.data.data
}

export async function revokeApiKey(keyId: string): Promise<void> {
  await client.delete(`/tenant/api-keys/${keyId}`)
}
