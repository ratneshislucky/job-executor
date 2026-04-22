import { useState, useEffect, useCallback } from 'react'
import {
  fetchSummary,
  fetchThroughputSeries,
  fetchJobTypeBreakdown,
  fetchProcessingTime,
  fetchWorkerOutcomes,
} from '../api/metrics'

// ── Tiny SVG line chart ────────────────────────────────────────────────────

interface LineSeries {
  name: string
  color: string
  points: Array<[number, number]>
}

function LineChart({ series, height = 100 }: { series: LineSeries[]; height?: number }) {
  const W = 600
  const H = height
  const PAD = 2

  const allPoints = series.flatMap(s => s.points)
  if (allPoints.length === 0) {
    return <p className="text-xs text-gray-400 text-center py-6">No data yet</p>
  }

  const xs = allPoints.map(p => p[0])
  const ys = allPoints.map(p => p[1])
  const minX = Math.min(...xs), maxX = Math.max(...xs)
  const minY = 0, maxY = Math.max(...ys) || 1

  const tx = (x: number) => PAD + ((x - minX) / (maxX - minX || 1)) * (W - PAD * 2)
  const ty = (y: number) => PAD + (1 - (y - minY) / (maxY - minY)) * (H - PAD * 2)

  const formatTime = (ts: number) => {
    const d = new Date(ts * 1000)
    return `${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}`
  }

  const tickCount = 5
  const tickXs = Array.from({ length: tickCount }, (_, i) =>
    minX + (i / (tickCount - 1)) * (maxX - minX)
  )

  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} className="w-full" style={{ height }}>
        {/* Grid lines */}
        {[0.25, 0.5, 0.75, 1].map(f => (
          <line key={f} x1={PAD} x2={W - PAD} y1={ty(maxY * f)} y2={ty(maxY * f)}
            stroke="#e5e7eb" strokeWidth="0.5" />
        ))}
        {/* Series */}
        {series.map(s => {
          if (s.points.length < 2) return null
          const d = s.points.map(([x, y], i) => `${i === 0 ? 'M' : 'L'}${tx(x)},${ty(y)}`).join(' ')
          return <path key={s.name} d={d} fill="none" stroke={s.color} strokeWidth="1.5"
            strokeLinejoin="round" strokeLinecap="round" />
        })}
      </svg>
      {/* X-axis labels */}
      <div className="flex justify-between px-0.5 mt-1">
        {tickXs.map(t => (
          <span key={t} className="text-xs text-gray-400">{formatTime(t)}</span>
        ))}
      </div>
    </div>
  )
}

// ── Horizontal bar chart ───────────────────────────────────────────────────

function BarChart({ data, color = '#6366f1', unit = '' }: {
  data: Array<{ label: string; value: number }>
  color?: string
  unit?: string
}) {
  if (data.length === 0) return <p className="text-xs text-gray-400 text-center py-4">No data yet</p>
  const max = Math.max(...data.map(d => d.value), 1)
  return (
    <div className="space-y-2">
      {data.map(d => (
        <div key={d.label} className="flex items-center gap-2">
          <span className="text-xs text-gray-500 w-28 truncate shrink-0">{d.label}</span>
          <div className="flex-1 bg-gray-100 rounded-full h-2 overflow-hidden">
            <div
              className="h-2 rounded-full transition-all duration-500"
              style={{ width: `${(d.value / max) * 100}%`, backgroundColor: color }}
            />
          </div>
          <span className="text-xs text-gray-600 w-16 text-right shrink-0">
            {d.value < 1 ? d.value.toFixed(1) : Math.round(d.value)}{unit}
          </span>
        </div>
      ))}
    </div>
  )
}

// ── Stat card ──────────────────────────────────────────────────────────────

function StatCard({ label, value, sub, color }: {
  label: string; value: string | number; sub?: string; color: string
}) {
  return (
    <div className={`rounded-xl p-4 border ${color}`}>
      <p className="text-xs font-medium text-gray-500 mb-1">{label}</p>
      <p className="text-2xl font-bold text-gray-900">{typeof value === 'number' ? Math.round(value) : value}</p>
      {sub && <p className="text-xs text-gray-400 mt-0.5">{sub}</p>}
    </div>
  )
}

// ── Main page ──────────────────────────────────────────────────────────────

export default function MetricsPage() {
  const [summary, setSummary] = useState<Awaited<ReturnType<typeof fetchSummary>> | null>(null)
  const [throughput, setThroughput] = useState<Awaited<ReturnType<typeof fetchThroughputSeries>> | null>(null)
  const [jobTypes, setJobTypes] = useState<Record<string, number>>({})
  const [processingTime, setProcessingTime] = useState<Awaited<ReturnType<typeof fetchProcessingTime>>>([])
  const [outcomes, setOutcomes] = useState<Record<string, number>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [lastRefresh, setLastRefresh] = useState<Date | null>(null)

  const load = useCallback(async () => {
    try {
      const [s, t, jt, pt, o] = await Promise.all([
        fetchSummary(),
        fetchThroughputSeries(),
        fetchJobTypeBreakdown(),
        fetchProcessingTime(),
        fetchWorkerOutcomes(),
      ])
      setSummary(s)
      setThroughput(t)
      setJobTypes(jt)
      setProcessingTime(pt)
      setOutcomes(o)
      setError(null)
      setLastRefresh(new Date())
    } catch {
      setError('Could not reach Prometheus. Is it running?')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
    const id = setInterval(load, 30_000)
    return () => clearInterval(id)
  }, [load])

  const jobTypeData = Object.entries(jobTypes)
    .map(([label, value]) => ({ label, value }))
    .sort((a, b) => b.value - a.value)
    .slice(0, 8)

  const ptData = processingTime
    .flatMap(r => [
      { label: `${r.jobType} p50`, value: r.p50 },
      { label: `${r.jobType} p95`, value: r.p95 },
    ])
    .filter(d => d.value > 0)
    .sort((a, b) => b.value - a.value)
    .slice(0, 10)

  const outcomeData = Object.entries(outcomes)
    .map(([label, value]) => ({ label, value }))
    .sort((a, b) => b.value - a.value)

  const outcomeColor = (label: string) =>
    label === 'success' ? '#22c55e' : label === 'failure' || label === 'exception' ? '#ef4444' : '#f59e0b'

  return (
    <div className="p-8 space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-semibold">Metrics</h2>
          {lastRefresh && (
            <p className="text-xs text-gray-400 mt-0.5">
              Updated {lastRefresh.toLocaleTimeString()} · auto-refresh every 30s
            </p>
          )}
        </div>
        <button
          onClick={load}
          disabled={loading}
          className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors"
        >
          {loading ? 'Loading…' : 'Refresh'}
        </button>
      </div>

      {error && (
        <div className="bg-red-50 border border-red-200 rounded-xl p-4 text-sm text-red-700">
          {error}
        </div>
      )}

      {/* Summary stats */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
        <StatCard label="Submitted" value={summary?.submitted ?? '—'} sub="all time" color="border-indigo-100 bg-indigo-50" />
        <StatCard label="Completed" value={summary?.completed ?? '—'} sub="all time" color="border-green-100 bg-green-50" />
        <StatCard label="Dead" value={summary?.dead ?? '—'} sub="all time" color="border-red-100 bg-red-50" />
        <StatCard label="Retried" value={summary?.retried ?? '—'} sub="all time" color="border-amber-100 bg-amber-50" />
      </div>

      <div className="grid grid-cols-3 gap-3">
        <StatCard label="Pending now" value={summary?.pending ?? '—'} sub="in queue" color="border-gray-200 bg-white" />
        <StatCard label="Running now" value={summary?.running ?? '—'} sub="being processed" color="border-blue-100 bg-blue-50" />
        <StatCard label="DLQ pending" value={summary?.dlq ?? '—'} sub="awaiting review" color="border-orange-100 bg-orange-50" />
      </div>

      {/* Throughput chart */}
      <div className="bg-white border border-gray-200 rounded-xl p-5">
        <h3 className="text-sm font-semibold mb-1">Job Throughput</h3>
        <p className="text-xs text-gray-400 mb-4">Cumulative count over time — last 1 hour</p>
        <LineChart
          height={110}
          series={[
            { name: 'Submitted', color: '#6366f1', points: throughput?.submitted ?? [] },
            { name: 'Completed', color: '#22c55e', points: throughput?.completed ?? [] },
            { name: 'Dead',      color: '#ef4444', points: throughput?.dead      ?? [] },
          ]}
        />
        <div className="flex gap-5 mt-3">
          {[
            { label: 'Submitted', color: '#6366f1' },
            { label: 'Completed', color: '#22c55e' },
            { label: 'Dead',      color: '#ef4444' },
          ].map(s => (
            <div key={s.label} className="flex items-center gap-1.5">
              <span className="w-3 h-0.5 inline-block rounded" style={{ backgroundColor: s.color }} />
              <span className="text-xs text-gray-500">{s.label}</span>
            </div>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
        {/* Job types */}
        <div className="bg-white border border-gray-200 rounded-xl p-5">
          <h3 className="text-sm font-semibold mb-1">Top Job Types</h3>
          <p className="text-xs text-gray-400 mb-4">Submissions in the last 24 hours</p>
          <BarChart data={jobTypeData} color="#6366f1" />
        </div>

        {/* Worker outcomes */}
        <div className="bg-white border border-gray-200 rounded-xl p-5">
          <h3 className="text-sm font-semibold mb-1">Worker Outcomes</h3>
          <p className="text-xs text-gray-400 mb-4">Executions by outcome in the last hour</p>
          {outcomeData.length === 0
            ? <p className="text-xs text-gray-400 text-center py-4">No data yet</p>
            : (
              <div className="space-y-2">
                {outcomeData.map(d => (
                  <div key={d.label} className="flex items-center gap-2">
                    <span className="text-xs text-gray-500 w-28 truncate shrink-0 capitalize">{d.label}</span>
                    <div className="flex-1 bg-gray-100 rounded-full h-2 overflow-hidden">
                      <div
                        className="h-2 rounded-full transition-all duration-500"
                        style={{
                          width: `${(d.value / Math.max(...outcomeData.map(o => o.value))) * 100}%`,
                          backgroundColor: outcomeColor(d.label),
                        }}
                      />
                    </div>
                    <span className="text-xs text-gray-600 w-12 text-right shrink-0">
                      {Math.round(d.value)}
                    </span>
                  </div>
                ))}
              </div>
            )
          }
        </div>
      </div>

      {/* Processing time */}
      {ptData.length > 0 && (
        <div className="bg-white border border-gray-200 rounded-xl p-5">
          <h3 className="text-sm font-semibold mb-1">Processing Time by Job Type</h3>
          <p className="text-xs text-gray-400 mb-4">p50 / p95 latency in milliseconds (5-minute window)</p>
          <BarChart data={ptData} color="#8b5cf6" unit="ms" />
        </div>
      )}
    </div>
  )
}
