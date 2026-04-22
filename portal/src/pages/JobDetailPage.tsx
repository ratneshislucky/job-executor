import { useState } from 'react'
import { useParams, Link, useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { getJob, getJobRuns, getJobEvents, cancelJob } from '../api/jobs'
import StatusBadge from '../components/StatusBadge'
import LoadingSpinner from '../components/LoadingSpinner'

type Tab = 'details' | 'runs' | 'events'

export default function JobDetailPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const qc = useQueryClient()
  const [tab, setTab] = useState<Tab>('details')

  const { data: job, isLoading } = useQuery({
    queryKey: ['job', id],
    queryFn: () => getJob(id!),
    refetchInterval: (q) => {
      const s = q.state.data?.status
      return s === 'PENDING' || s === 'RUNNING' ? 3000 : false
    },
  })

  const { data: runs } = useQuery({
    queryKey: ['job-runs', id],
    queryFn: () => getJobRuns(id!),
    enabled: tab === 'runs',
  })

  const { data: events } = useQuery({
    queryKey: ['job-events', id],
    queryFn: () => getJobEvents(id!),
    enabled: tab === 'events',
  })

  const cancelMutation = useMutation({
    mutationFn: () => cancelJob(id!),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['job', id] })
      qc.invalidateQueries({ queryKey: ['jobs'] })
    },
  })

  if (isLoading) return <div className="flex items-center justify-center h-full"><LoadingSpinner size="lg" /></div>
  if (!job) return <div className="p-8 text-red-500">Job not found</div>

  return (
    <div className="p-8 space-y-5">
      <div className="flex items-start justify-between">
        <div>
          <Link to="/jobs" className="text-sm text-indigo-600 hover:underline">← Jobs</Link>
          <h2 className="text-xl font-semibold mt-1 font-mono text-sm">{job.jobId}</h2>
          <div className="flex items-center gap-3 mt-1">
            <StatusBadge status={job.status} />
            <span className="text-sm text-gray-500">{job.type}</span>
            <span className="text-sm text-gray-400">Priority {job.priority}</span>
          </div>
        </div>
        {job.status === 'PENDING' && (
          <button
            onClick={() => { if (confirm('Cancel this job?')) cancelMutation.mutate() }}
            disabled={cancelMutation.isPending}
            className="bg-red-50 border border-red-200 text-red-700 hover:bg-red-100 px-3 py-1.5 rounded-lg text-sm transition-colors disabled:opacity-60"
          >
            Cancel Job
          </button>
        )}
      </div>

      <div className="flex gap-1 border-b border-gray-200">
        {(['details', 'runs', 'events'] as Tab[]).map((t) => (
          <button key={t} onClick={() => setTab(t)}
            className={`px-4 py-2 text-sm font-medium capitalize transition-colors ${tab === t ? 'border-b-2 border-indigo-600 text-indigo-600' : 'text-gray-500 hover:text-gray-700'}`}>
            {t}
          </button>
        ))}
      </div>

      {tab === 'details' && (
        <div className="space-y-4">
          <InfoGrid>
            <InfoRow label="Status" value={<StatusBadge status={job.status} />} />
            <InfoRow label="Attempts" value={`${job.attemptsMade} / ${job.maxAttempts}`} />
            <InfoRow label="Created" value={new Date(job.createdAt).toLocaleString()} />
            <InfoRow label="Updated" value={new Date(job.updatedAt).toLocaleString()} />
            {job.scheduledAt && <InfoRow label="Scheduled at" value={new Date(job.scheduledAt).toLocaleString()} />}
            {job.nextAttemptAt && <InfoRow label="Next attempt" value={new Date(job.nextAttemptAt).toLocaleString()} />}
          </InfoGrid>
          <div>
            <h3 className="text-sm font-medium text-gray-700 mb-2">Payload</h3>
            <pre className="bg-gray-50 border border-gray-200 rounded-lg p-4 text-xs overflow-auto max-h-60">{JSON.stringify(job.payload, null, 2)}</pre>
          </div>
          {job.metadata && Object.keys(job.metadata).length > 0 && (
            <div>
              <h3 className="text-sm font-medium text-gray-700 mb-2">Metadata</h3>
              <pre className="bg-gray-50 border border-gray-200 rounded-lg p-4 text-xs">{JSON.stringify(job.metadata, null, 2)}</pre>
            </div>
          )}
          {job.latestRun && (
            <div>
              <h3 className="text-sm font-medium text-gray-700 mb-2">Latest Run</h3>
              <InfoGrid>
                <InfoRow label="Outcome" value={<StatusBadge status={job.latestRun.outcome} />} />
                <InfoRow label="Worker" value={job.latestRun.workerId} />
                <InfoRow label="Duration" value={job.latestRun.durationMs != null ? `${job.latestRun.durationMs} ms` : '—'} />
                {job.latestRun.errorMessage && <InfoRow label="Error" value={job.latestRun.errorMessage} />}
              </InfoGrid>
            </div>
          )}
        </div>
      )}

      {tab === 'runs' && (
        <div className="space-y-3">
          {!runs ? <div className="flex justify-center py-6"><LoadingSpinner /></div>
            : !Array.isArray(runs) || runs.length === 0 ? <p className="text-gray-400 text-sm">No runs yet</p>
            : runs.map((run) => (
              <div key={run.runId} className="bg-white border border-gray-200 rounded-xl p-4 text-sm space-y-2">
                <div className="flex items-center justify-between">
                  <span className="font-medium">Attempt #{run.attemptNumber}</span>
                  <StatusBadge status={run.outcome} />
                </div>
                <InfoGrid>
                  <InfoRow label="Worker" value={run.workerId} />
                  <InfoRow label="Duration" value={run.durationMs != null ? `${run.durationMs} ms` : '—'} />
                  <InfoRow label="Started" value={new Date(run.startedAt).toLocaleString()} />
                  {run.finishedAt && <InfoRow label="Finished" value={new Date(run.finishedAt).toLocaleString()} />}
                </InfoGrid>
                {run.errorMessage && (
                  <div className="bg-red-50 rounded-lg p-3 text-xs text-red-700">{run.errorMessage}</div>
                )}
                {run.result && (
                  <pre className="bg-gray-50 rounded-lg p-3 text-xs overflow-auto max-h-40">{JSON.stringify(run.result, null, 2)}</pre>
                )}
              </div>
            ))}
        </div>
      )}

      {tab === 'events' && (
        <div>
          {!events ? <div className="flex justify-center py-6"><LoadingSpinner /></div>
            : !Array.isArray(events) || events.length === 0 ? <p className="text-gray-400 text-sm">No events</p>
            : (
              <ol className="space-y-4">
                {events.map((ev, i) => (
                  <li key={i} className="flex gap-4">
                    <div className="flex flex-col items-center">
                      <div className="w-2.5 h-2.5 rounded-full bg-indigo-400 mt-1 shrink-0" />
                      {i < events.length - 1 && <div className="w-px flex-1 bg-gray-200 mt-1" />}
                    </div>
                    <div className="pb-4 text-sm">
                      <p className="font-medium">{ev.eventType}</p>
                      <p className="text-gray-400 text-xs">{new Date(ev.occurredAt).toLocaleString()}</p>
                      {ev.fromStatus && (
                        <p className="text-xs text-gray-500 mt-1 flex items-center gap-1">
                          <StatusBadge status={ev.fromStatus} /> → <StatusBadge status={ev.toStatus} />
                        </p>
                      )}
                      {ev.workerId && <p className="text-xs text-gray-400 mt-0.5">Worker: {ev.workerId}</p>}
                    </div>
                  </li>
                ))}
              </ol>
            )}
        </div>
      )}
    </div>
  )
}

function InfoGrid({ children }: { children: React.ReactNode }) {
  return <div className="bg-white border border-gray-200 rounded-xl divide-y divide-gray-50">{children}</div>
}

function InfoRow({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex justify-between items-center px-4 py-2.5 text-sm">
      <span className="text-gray-500">{label}</span>
      <span className="font-medium text-right max-w-xs truncate">{value}</span>
    </div>
  )
}
