import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { listAdminTenants, createAdminTenant, createAdminApiKey, deactivateTenant } from '../api/admin'
import type { AdminTenant } from '../types'
import StatusBadge from '../components/StatusBadge'

const TIERS = ['FREE', 'PRO', 'ENTERPRISE']

export default function AdminPage() {
  const [secret, setSecret] = useState(() => localStorage.getItem('adminSecret') ?? '')
  const [authed, setAuthed] = useState(false)
  const [tenants, setTenants] = useState<AdminTenant[]>([])
  const [showCreate, setShowCreate] = useState(false)
  const [name, setName] = useState('')
  const [tier, setTier] = useState('FREE')
  const [newKeyInfo, setNewKeyInfo] = useState<{ tenantId: string; rawKey: string } | null>(null)

  const loadTenants = useMutation({
    mutationFn: () => listAdminTenants(secret),
    onSuccess: (data) => { setTenants(data); setAuthed(true); localStorage.setItem('adminSecret', secret) },
  })

  const createTenantMutation = useMutation({
    mutationFn: () => createAdminTenant(secret, { name, tier }),
    onSuccess: (t) => { setTenants((prev) => [t, ...prev]); setShowCreate(false); setName('') },
  })

  const createKeyMutation = useMutation({
    mutationFn: (tenantId: string) => createAdminApiKey(secret, tenantId, 'Portal Key'),
    onSuccess: (data, tenantId) => setNewKeyInfo({ tenantId, rawKey: data.rawKey }),
  })

  const deactivateMutation = useMutation({
    mutationFn: (tenantId: string) => deactivateTenant(secret, tenantId),
    onSuccess: (_, tenantId) => setTenants((prev) => prev.map((t) => t.tenantId === tenantId ? { ...t, isActive: false } : t)),
  })

  if (!authed) {
    return (
      <div className="p-8 max-w-sm">
        <h2 className="text-xl font-semibold mb-5">Admin Access</h2>
        <div className="bg-white border border-gray-200 rounded-xl p-5 space-y-4">
          <div>
            <label className="block text-sm font-medium text-gray-700 mb-1">Admin Secret</label>
            <input
              type="password"
              value={secret}
              onChange={(e) => setSecret(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && loadTenants.mutate()}
              placeholder="changeme-dev"
              className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400"
            />
          </div>
          {loadTenants.error && <p className="text-sm text-red-600">Invalid secret or server error</p>}
          <button
            onClick={() => loadTenants.mutate()}
            disabled={loadTenants.isPending}
            className="w-full bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white py-2 rounded-lg text-sm font-medium transition-colors"
          >
            {loadTenants.isPending ? 'Connecting…' : 'Connect'}
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="p-8 space-y-5">
      <div className="flex items-center justify-between">
        <h2 className="text-xl font-semibold">Admin — Tenants</h2>
        <div className="flex gap-2">
          <button onClick={() => loadTenants.mutate()} className="text-sm text-gray-500 hover:text-gray-700 transition-colors">Refresh</button>
          <button onClick={() => setShowCreate((v) => !v)} className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
            {showCreate ? 'Cancel' : '+ New Tenant'}
          </button>
        </div>
      </div>

      {newKeyInfo && (
        <div className="bg-green-50 border border-green-200 rounded-xl p-4">
          <p className="text-sm font-medium text-green-800 mb-1">API Key created for {newKeyInfo.tenantId} — copy now:</p>
          <code className="text-xs bg-white border border-green-200 rounded px-3 py-2 block font-mono break-all">{newKeyInfo.rawKey}</code>
          <button onClick={() => setNewKeyInfo(null)} className="text-xs text-green-600 mt-2 hover:underline">Dismiss</button>
        </div>
      )}

      {showCreate && (
        <div className="bg-white border border-gray-200 rounded-xl p-5 space-y-4">
          <h3 className="text-sm font-semibold">Create Tenant</h3>
          <div className="grid grid-cols-2 gap-4">
            <div>
              <label className="block text-sm text-gray-700 mb-1">Name</label>
              <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Acme Corp" className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400" />
            </div>
            <div>
              <label className="block text-sm text-gray-700 mb-1">Tier</label>
              <select value={tier} onChange={(e) => setTier(e.target.value)} className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400">
                {TIERS.map((t) => <option key={t}>{t}</option>)}
              </select>
            </div>
          </div>
          {createTenantMutation.error && <p className="text-sm text-red-600">{(createTenantMutation.error as any)?.response?.data?.error?.message ?? 'Error'}</p>}
          <button onClick={() => createTenantMutation.mutate()} disabled={createTenantMutation.isPending || !name} className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
            {createTenantMutation.isPending ? 'Creating…' : 'Create Tenant'}
          </button>
        </div>
      )}

      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        {!tenants.length ? (
          <p className="text-center py-10 text-gray-400">No tenants</p>
        ) : (
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-gray-100 bg-gray-50">
                <th className="text-left px-4 py-3 font-medium text-gray-500">Tenant ID</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Name</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Tier</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Status</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Created</th>
                <th className="px-4 py-3"></th>
              </tr>
            </thead>
            <tbody>
              {tenants.map((t) => (
                <tr key={t.tenantId} className="border-b border-gray-50">
                  <td className="px-4 py-3 font-mono text-xs text-indigo-600">{t.tenantId}</td>
                  <td className="px-4 py-3 font-medium">{t.name}</td>
                  <td className="px-4 py-3"><span className="bg-purple-50 text-purple-700 px-2 py-0.5 rounded-full text-xs font-medium">{"—"}</span></td>
                  <td className="px-4 py-3">
                    <span className={`inline-flex px-2 py-0.5 rounded-full text-xs font-medium ${t.isActive ? 'bg-green-100 text-green-700' : 'bg-gray-100 text-gray-500'}`}>
                      {t.isActive ? 'Active' : 'Inactive'}
                    </span>
                  </td>
                  <td className="px-4 py-3 text-gray-500">{new Date(t.createdAt).toLocaleDateString()}</td>
                  <td className="px-4 py-3">
                    <div className="flex gap-3 justify-end">
                      <button onClick={() => createKeyMutation.mutate(t.tenantId)} className="text-xs text-indigo-600 hover:underline">
                        Get API Key
                      </button>
                      {t.isActive && (
                        <button
                          onClick={() => { if (confirm(`Deactivate ${t.name}?`)) deactivateMutation.mutate(t.tenantId) }}
                          className="text-xs text-red-600 hover:underline"
                        >
                          Deactivate
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  )
}
