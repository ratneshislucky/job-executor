import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { getTenant } from '../api/tenant'
import LoadingSpinner from '../components/LoadingSpinner'

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between items-center px-4 py-2.5 text-sm">
      <span className="text-gray-500">{label}</span>
      <span className="font-medium text-right">{value}</span>
    </div>
  )
}

export default function DashboardPage() {
  const { data: tenant, isLoading, error } = useQuery({ queryKey: ['tenant'], queryFn: getTenant })

  if (isLoading) return <div className="flex items-center justify-center h-full"><LoadingSpinner size="lg" /></div>
  if (error || !tenant) return <div className="p-8 text-red-500">Failed to load tenant info. Check your API key.</div>

  return (
    <div className="p-8 space-y-6">
      <div>
        <h2 className="text-xl font-semibold">{tenant.name}</h2>
        <p className="text-sm text-gray-500 mt-0.5">{tenant.tenantId} · {tenant.slug}</p>
        <p className="text-xs text-gray-400 mt-0.5">Member since {new Date(tenant.createdAt).toLocaleDateString()}</p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div>
          <h3 className="text-xs font-semibold text-gray-400 uppercase tracking-wide mb-3">Quota Config</h3>
          <div className="bg-white rounded-xl border border-gray-200 divide-y divide-gray-50">
            <Row label="Rate limit" value={`${tenant.quota.rateLimitPerMin} req / min`} />
            <Row label="Max concurrency" value={String(tenant.quota.maxConcurrentJobs)} />
            <Row label="Idempotency TTL" value={`${tenant.quota.idempotencyTtlHours} hours`} />
            <Row label="Job topic" value={tenant.quota.kafkaJobTopic} />
            <Row label="DLQ topic" value={tenant.quota.kafkaDlqTopic} />
          </div>
        </div>
        <div>
          <h3 className="text-xs font-semibold text-gray-400 uppercase tracking-wide mb-3">Retry Config</h3>
          <div className="bg-white rounded-xl border border-gray-200 divide-y divide-gray-50">
            <Row label="Max attempts" value={String(tenant.retry.maxAttempts)} />
            <Row label="Base delay" value={`${tenant.retry.baseDelayMs} ms`} />
            <Row label="Max delay" value={`${tenant.retry.maxDelayMs / 1000} s`} />
            <Row label="Backoff" value={tenant.retry.backoffStrategy} />
            <Row label="Jitter" value={tenant.retry.jitterEnabled ? 'Enabled' : 'Disabled'} />
          </div>
        </div>
      </div>

      <div className="flex gap-3">
        <Link to="/jobs/new" className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
          Submit Job
        </Link>
        <Link to="/jobs" className="bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 px-4 py-2 rounded-lg text-sm font-medium transition-colors">
          View Jobs
        </Link>
        <Link to="/dlq" className="bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 px-4 py-2 rounded-lg text-sm font-medium transition-colors">
          Dead Letter Queue
        </Link>
      </div>
    </div>
  )
}
