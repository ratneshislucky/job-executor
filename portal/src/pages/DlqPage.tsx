import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { listDlq, replayDlq, discardDlq } from '../api/dlq'
import StatusBadge from '../components/StatusBadge'
import LoadingSpinner from '../components/LoadingSpinner'

export default function DlqPage() {
  const [cursor, setCursor] = useState<string | undefined>()
  const qc = useQueryClient()

  const { data, isLoading } = useQuery({
    queryKey: ['dlq', cursor],
    queryFn: () => listDlq({ cursor, limit: 20 }),
  })

  const replayMutation = useMutation({
    mutationFn: (jobId: string) => replayDlq(jobId),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['dlq'] }),
  })

  const discardMutation = useMutation({
    mutationFn: ({ jobId, reason }: { jobId: string; reason: string }) => discardDlq(jobId, reason),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['dlq'] }),
  })

  function handleDiscard(jobId: string) {
    const reason = prompt('Reason for discarding:')
    if (reason !== null) discardMutation.mutate({ jobId, reason: reason || 'No reason provided' })
  }

  return (
    <div className="p-8 space-y-5">
      <h2 className="text-xl font-semibold">Dead Letter Queue</h2>

      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden">
        {isLoading ? (
          <div className="flex justify-center py-10"><LoadingSpinner /></div>
        ) : !data?.items.length ? (
          <p className="text-center py-10 text-gray-400">No DLQ entries</p>
        ) : (
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b border-gray-100 bg-gray-50">
                <th className="text-left px-4 py-3 font-medium text-gray-500">Job ID</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Type</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Final Error</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Attempts</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Status</th>
                <th className="text-left px-4 py-3 font-medium text-gray-500">Moved At</th>
                <th className="px-4 py-3"></th>
              </tr>
            </thead>
            <tbody>
              {data.items.map((entry) => (
                <tr key={entry.jobId} className="border-b border-gray-50">
                  <td className="px-4 py-3">
                    <Link to={`/jobs/${entry.jobId}`} className="font-mono text-xs text-indigo-600 hover:underline">{entry.jobId}</Link>
                  </td>
                  <td className="px-4 py-3">{entry.jobType}</td>
                  <td className="px-4 py-3 text-red-600 max-w-xs truncate" title={entry.finalError}>{entry.finalError}</td>
                  <td className="px-4 py-3">{entry.totalAttempts}</td>
                  <td className="px-4 py-3"><StatusBadge status={entry.dlqStatus} /></td>
                  <td className="px-4 py-3 text-gray-500">{new Date(entry.createdAt).toLocaleString()}</td>
                  <td className="px-4 py-3">
                    <div className="flex gap-2 justify-end">
                      <button onClick={() => replayMutation.mutate(entry.jobId)} disabled={replayMutation.isPending}
                        className="text-xs bg-green-50 border border-green-200 text-green-700 hover:bg-green-100 px-2.5 py-1 rounded-md transition-colors disabled:opacity-60">
                        Replay
                      </button>
                      <button onClick={() => handleDiscard(entry.jobId)} disabled={discardMutation.isPending}
                        className="text-xs bg-gray-50 border border-gray-200 text-gray-600 hover:bg-gray-100 px-2.5 py-1 rounded-md transition-colors disabled:opacity-60">
                        Discard
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div className="flex justify-end text-sm">
        <button onClick={() => setCursor(data?.nextCursor ?? undefined)} disabled={!data?.hasMore}
          className="px-3 py-1 border border-gray-300 rounded-md hover:bg-gray-50 disabled:opacity-40 transition-colors">
          Next →
        </button>
      </div>
    </div>
  )
}
