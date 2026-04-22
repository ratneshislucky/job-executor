import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { validateApiKey } from '../api/auth'
import { createAdminTenant, createAdminApiKey } from '../api/admin'

type Tab = 'login' | 'register'

const TIERS = [
  { value: 'FREE', label: 'Free', desc: '10 req/min · 5 concurrent · 3 retries' },
  { value: 'PRO', label: 'Pro', desc: '500 req/min · 50 concurrent · 5 retries' },
  { value: 'ENTERPRISE', label: 'Enterprise', desc: 'Custom limits' },
]

export default function LoginPage() {
  const [tab, setTab] = useState<Tab>('login')
  const { login } = useAuth()
  const navigate = useNavigate()

  return (
    <div className="min-h-screen flex items-center justify-center bg-slate-900">
      <div className="w-full max-w-md">
        <div className="text-center mb-8">
          <div className="inline-flex items-center justify-center w-12 h-12 bg-indigo-600 rounded-xl mb-3">
            <span className="text-white text-xl">⚙</span>
          </div>
          <h1 className="text-2xl font-bold text-white">Job Executor Portal</h1>
          <p className="text-slate-400 text-sm mt-1">Distributed task queue platform</p>
        </div>

        <div className="bg-white rounded-xl shadow-xl overflow-hidden">
          <div className="flex border-b border-gray-100">
            <TabBtn active={tab === 'login'} onClick={() => setTab('login')}>Sign In</TabBtn>
            <TabBtn active={tab === 'register'} onClick={() => setTab('register')}>Register Tenant</TabBtn>
          </div>
          <div className="p-6">
            {tab === 'login'
              ? <LoginForm login={login} navigate={navigate} />
              : <RegisterForm login={login} navigate={navigate} />}
          </div>
        </div>
      </div>
    </div>
  )
}

function TabBtn({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      onClick={onClick}
      className={`flex-1 py-3 text-sm font-medium transition-colors ${active ? 'text-indigo-600 border-b-2 border-indigo-600 bg-indigo-50/40' : 'text-gray-500 hover:text-gray-700'}`}
    >
      {children}
    </button>
  )
}

function LoginForm({ login, navigate }: { login: (k: string) => void; navigate: (p: string) => void }) {
  const [tenantName, setTenantName] = useState('')
  const [apiKey, setApiKey] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!apiKey.trim()) return
    setLoading(true)
    setError('')
    try {
      await validateApiKey(apiKey.trim())
      login(apiKey.trim())
      navigate('/')
    } catch (err: any) {
      setError('Invalid API key or server unreachable.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1">Tenant Name</label>
        <input
          type="text"
          value={tenantName}
          onChange={(e) => setTenantName(e.target.value)}
          placeholder="e.g. Acme Corp"
          className={input}
        />
      </div>
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1">API Key</label>
        <input
          type="password"
          value={apiKey}
          onChange={(e) => setApiKey(e.target.value)}
          placeholder="tq_live_..."
          className={input}
          autoFocus
        />
        <p className="text-xs text-gray-400 mt-1">Your API key was shown once when your tenant was registered.</p>
      </div>
      {error && <p className="text-sm text-red-600 bg-red-50 p-3 rounded-lg">{error}</p>}
      <button
        type="submit"
        disabled={loading || !apiKey.trim()}
        className="w-full bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white rounded-lg py-2.5 text-sm font-medium transition-colors"
      >
        {loading ? 'Signing in…' : 'Sign In'}
      </button>
    </form>
  )
}

function RegisterForm({ login, navigate }: { login: (k: string) => void; navigate: (p: string) => void }) {
  const [tenantName, setTenantName] = useState('')
  const [tier, setTier] = useState('FREE')
  const [adminSecret, setAdminSecret] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [createdKey, setCreatedKey] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)

  async function handleRegister(e: React.FormEvent) {
    e.preventDefault()
    if (!tenantName.trim() || !adminSecret.trim()) return
    setLoading(true)
    setError('')
    try {
      const tenant = await createAdminTenant(adminSecret, { name: tenantName.trim(), tier })
      const keyData = await createAdminApiKey(adminSecret, tenant.tenantId, `${tenantName.trim()} default key`)
      setCreatedKey(keyData.rawKey)
    } catch (err: any) {
      setError(err.response?.data?.error?.message ?? 'Failed to register. Check your admin secret.')
    } finally {
      setLoading(false)
    }
  }

  async function copyAndLogin() {
    if (!createdKey) return
    await navigator.clipboard.writeText(createdKey).catch(() => {})
    setCopied(true)
    login(createdKey)
    navigate('/')
  }

  if (createdKey) {
    return (
      <div className="space-y-4">
        <div className="flex items-center gap-2 text-green-700">
          <span className="text-lg">✓</span>
          <span className="font-medium text-sm">Tenant registered successfully!</span>
        </div>
        <div className="bg-amber-50 border border-amber-200 rounded-lg p-4">
          <p className="text-xs font-medium text-amber-800 mb-2">Save this API key — it will never be shown again:</p>
          <code className="block text-xs font-mono bg-white border border-amber-200 rounded px-3 py-2 break-all text-gray-800">
            {createdKey}
          </code>
        </div>
        <button
          onClick={copyAndLogin}
          className="w-full bg-indigo-600 hover:bg-indigo-700 text-white rounded-lg py-2.5 text-sm font-medium transition-colors"
        >
          {copied ? 'Copied! Going to dashboard…' : 'Copy Key & Go to Dashboard'}
        </button>
      </div>
    )
  }

  return (
    <form onSubmit={handleRegister} className="space-y-4">
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1">Tenant Name</label>
        <input
          type="text"
          value={tenantName}
          onChange={(e) => setTenantName(e.target.value)}
          placeholder="e.g. Acme Corp"
          className={input}
          autoFocus
        />
      </div>
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-2">Plan</label>
        <div className="space-y-2">
          {TIERS.map((t) => (
            <label key={t.value} className={`flex items-start gap-3 p-3 rounded-lg border cursor-pointer transition-colors ${tier === t.value ? 'border-indigo-400 bg-indigo-50' : 'border-gray-200 hover:border-gray-300'}`}>
              <input type="radio" name="tier" value={t.value} checked={tier === t.value} onChange={() => setTier(t.value)} className="mt-0.5" />
              <div>
                <p className="text-sm font-medium text-gray-800">{t.label}</p>
                <p className="text-xs text-gray-500">{t.desc}</p>
              </div>
            </label>
          ))}
        </div>
      </div>
      <div>
        <label className="block text-sm font-medium text-gray-700 mb-1">Admin Secret</label>
        <input
          type="password"
          value={adminSecret}
          onChange={(e) => setAdminSecret(e.target.value)}
          placeholder="changeme-dev"
          className={input}
        />
        <p className="text-xs text-gray-400 mt-1">Required to provision a new tenant. Ask your platform admin.</p>
      </div>
      {error && <p className="text-sm text-red-600 bg-red-50 p-3 rounded-lg">{error}</p>}
      <button
        type="submit"
        disabled={loading || !tenantName.trim() || !adminSecret.trim()}
        className="w-full bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white rounded-lg py-2.5 text-sm font-medium transition-colors"
      >
        {loading ? 'Registering…' : 'Register & Get API Key'}
      </button>
    </form>
  )
}

const input = 'w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400'
