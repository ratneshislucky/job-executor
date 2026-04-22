import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router-dom'
import { listJobs } from '../api/jobs'
import StatusBadge from '../components/StatusBadge'
import LoadingSpinner from '../components/LoadingSpinner'

const STATUSES = ['', 'PENDING', 'RUNNING', 'COMPLETED', 'FAILED', 'DEAD', 'CANCELLED']

export default function JobsPage() {
  const navigate = useNavigate()
  const [status, setStatus] = useState('')
  const [cursor, setCursor] = useState<string | undefined>()
  const [cursorStack, setCursorStack] = useState<string[]>([])

  const { data, isLoading, error } = useQuery({
    queryKey: ['jobs', status, cursor],
    queryFn: () => listJobs({ status: status || undefined, cursor, limit: 20 }),
  })

  function nextPage() {
    if (data?.nextCursor) {
      setCursorStack((s) => [...s, cursor ?? ''])
      setCursor(data.nextCursor!)
    }
  }

  function prevPage() {
    const stack = [...cursorStack]
    const prev = stack.pop()
    setCursorStack(stack)
    setCursor(prev || undefined)
  }

  return (
    <div className="p-8 space-y-5">
      <div className="flex items-center justify-between">
        <h2 className="text-xl font-semibold">Jobs</h2>
        <Link to="/jobs/new" className="bg-indigo-600 hover:bg-indigo-700 text-white px-4 py-2 rounded-lg text-sm font-medium transition-colors">
          + Submit Job
        </Link>
      </div>

      <div className="flex gap-3">
        <select
          value={status}
          onChange={(e) => { setStatus(e.target.value); setCursor(undefined); setCursorStack([]) }}
          className="border border-gray-300 rounded-lg px-3 py-1.5 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400"
        >
          {STATUSES.map((s) => <option key={s} value={s}>{s || 'All statuses'}</option>)}
        </select>
      </div>

      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        {isLoading ? (
          <div className="flex justify-center py-10"><LoadingSpinner /></div>
        ) : error ? (
          <p className="text-center py-10 text-red-500">Failed to load jobs</p>
        ) : !data?.items.length ? (
          <p className="text-center py-10 text-gray-400">No jobs found</p>
        ) : (
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-gray-100 bg-gray-50">
                <th className="text-left px-4 py-3 font-medium text-gray-500">Job ID</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Type</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Status</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Priority</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Attempts</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Created</th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((job) => (
                <tr key={job.jobId} onClick={() => navigate(`/jobs/${job.jobId}`)} className="border-b border-gray-50 hover:bg-gray-50 cursor-pointer transition-colors">
                  <td className="px-4 py-3 font-mono text-xs text-indigo-600">{job.jobId}</td>
                  <td className="px-4 py-3">{job.type}</td>
                  <td className="px-4 py-3"><StatusBadge status={job.status} /></td>
                  <td className="px-4 py-3">{job.priority}</td>
                  <td className="px-4 py-3">{job.attemptsMade}</td>
                  <td className="px-4 py-3 text-gray-500">{new Date(job.createdAt).toLocaleString()}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div className="flex items-center justify-between text-sm text-gray-500">
        <span>{data ? `${data.items.length} shown` : ''}</span>
        <div className="flex gap-2">
          <button onClick={prevPage} disabled={cursorStack.length === 0} className="px-3 py-1 border border-gray-300 rounded-md hover:bg-gray-50 disabled:opacity-40 transition-colors">← Prev</button>
          <button onClick={nextPage} disabled={!data?.hasMore} className="px-3 py-1 border border-gray-300 rounded-md hover:bg-gray-50 disabled:opacity-40 transition-colors">Next →</button>
        </div>
      </div>
    </div>
  )
}
