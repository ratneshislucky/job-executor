import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { listApiKeys, createApiKey, revokeApiKey } from '../api/tenant'

const SCOPES = ['submit', 'read', 'admin']

export default function ApiKeysPage() {
  const qc = useQueryClient()
  const [showForm, setShowForm] = useState(false)
  const [description, setDescription] = useState('')
  const [scopes, setScopes] = useState<string[]>(['submit', 'read'])
  const [expiresAt, setExpiresAt] = useState('')
  const [newKey, setNewKey] = useState<string | null>(null)

  const { data: keys, isLoading } = useQuery({ queryKey: ['api-keys'], queryFn: listApiKeys })

  const createMutation = useMutation({
    mutationFn: () => createApiKey({ description, scopes, expires_at: expiresAt ? new Date(expiresAt).toISOString() : undefined }),
    onSuccess: (data) => {
      setNewKey(data.rawKey)
      setShowForm(false)
      setDescription('')
      setScopes(['submit', 'read'])
      setExpiresAt('')
      qc.invalidateQueries({ queryKey: ['api-keys'] })
    },
  })

  const revokeMutation = useMutation({
    mutationFn: (keyId: string) => revokeApiKey(keyId),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['api-keys'] }),
  })

  function toggleScope(s: string) {
    setScopes((prev) => prev.includes(s) ? prev.filter((x) => x !== s) : [...prev, s])
  }

  return (
    <div className="p-8 space-y-5">
      <div className="flex items-center justify-between">
        <h2 className="text-xl font-semibold">API Keys</h2>
        <button onClick={() => setShowForm((v) => !v)} className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
          {showForm ? 'Cancel' : '+ New Key'}
        </button>
      </div>

      {newKey && (
        <div className="bg-green-50 border border-green-200 rounded-xl p-4">
          <p className="text-sm font-medium text-green-800 mb-2">Key created — copy it now, it won't be shown again:</p>
          <code className="text-xs bg-white border border-green-200 rounded px-3 py-2 block font-mono break-all">{newKey}</code>
          <button onClick={() => setNewKey(null)} className="text-xs text-green-600 mt-2 hover:underline">Dismiss</button>
        </div>
      )}

      {showForm && (
        <div className="bg-white border border-gray-200 rounded-xl p-5 space-y-4">
          <h3 className="text-sm font-semibold">Create API Key</h3>
          <div>
            <label className="block text-sm text-gray-700 mb-1">Description</label>
            <input value={description} onChange={(e) => setDescription(e.target.value)} placeholder="e.g. CI Pipeline" className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400" />
          </div>
          <div>
            <label className="block text-sm text-gray-700 mb-2">Scopes</label>
            <div className="flex gap-3">
              {SCOPES.map((s) => (
                <label key={s} className="flex items-center gap-1.5 text-sm cursor-pointer">
                  <input type="checkbox" checked={scopes.includes(s)} onChange={() => toggleScope(s)} className="rounded" />
                  {s}
                </label>
              ))}
            </div>
          </div>
          <div>
            <label className="block text-sm text-gray-700 mb-1">Expires At (optional)</label>
            <input type="datetime-local" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} className="border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400" />
          </div>
          {createMutation.error && <p className="text-sm text-red-600">{(createMutation.error as any)?.response?.data?.error?.message ?? 'Error creating key'}</p>}
          <button onClick={() => createMutation.mutate()} disabled={createMutation.isPending || !description} className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
            {createMutation.isPending ? 'Creating…' : 'Create Key'}
          </button>
        </div>
      )}

      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        {isLoading ? (
          <p className="text-center py-10 text-gray-400">Loading…</p>
        ) : !keys?.length ? (
          <p className="text-center py-10 text-gray-400">No API keys</p>
        ) : (
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-gray-100 bg-gray-50">
                <th className="text-left px-4 py-3 font-medium text-gray-500">Key</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Description</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Scopes</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Last Used</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Expires</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Status</th>
                <th className="px-4 py-3"></th>
              </tr>
            </thead>
            <tbody>
              {keys.map((key) => (
                <tr key={key.keyId} className="border-b border-gray-50">
                  <td className="px-4 py-3 font-mono text-xs">{key.keyPrefix}…</td>
                  <td className="px-4 py-3">{key.description}</td>
                  <td className="px-4 py-3 text-gray-400 text-xs">—</td>
                  <td className="px-4 py-3 text-gray-500">{key.lastUsedAt ? new Date(key.lastUsedAt).toLocaleDateString() : '—'}</td>
                  <td className="px-4 py-3 text-gray-500">{key.expiresAt ? new Date(key.expiresAt).toLocaleDateString() : 'Never'}</td>
                  <td className="px-4 py-3">
                    <span className={`inline-flex px-2 py-0.5 rounded-full text-xs font-medium ${!key.isActive ? 'bg-red-100 text-red-700' : 'bg-green-100 text-green-700'}`}>
                      {!key.isActive ? 'Revoked' : 'Active'}
                    </span>
                  </td>
                  <td className="px-4 py-3">
                    {key.isActive && (
                      <button
                        onClick={() => { if (confirm('Revoke this key?')) revokeMutation.mutate(key.keyId) }}
                        className="text-xs text-red-600 hover:underline"
                      >
                        Revoke
                      </button>
                    )}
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
