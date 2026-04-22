import { useState } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { v4 as uuidv4 } from 'uuid'
import { submitJob } from '../api/jobs'

export default function SubmitJobPage() {
  const navigate = useNavigate()
  const qc = useQueryClient()

  const [type, setType] = useState('')
  const [payload, setPayload] = useState('{\n  \n}')
  const [priority, setPriority] = useState('5')
  const [scheduledAt, setScheduledAt] = useState('')
  const [maxAttempts, setMaxAttempts] = useState('')
  const [metadataRaw, setMetadataRaw] = useState('')
  const [payloadError, setPayloadError] = useState('')

  const mutation = useMutation({
    mutationFn: async () => {
      let parsedPayload: Record<string, unknown>
      try {
        parsedPayload = JSON.parse(payload)
      } catch {
        throw new Error('Payload must be valid JSON')
      }

      const options: any = {}
      if (priority) options.priority = parseInt(priority)
      if (scheduledAt) options.scheduled_at = new Date(scheduledAt).toISOString()
      if (maxAttempts) options.max_attempts = parseInt(maxAttempts)
      if (metadataRaw.trim()) {
        try { options.metadata = JSON.parse(metadataRaw) } catch { throw new Error('Metadata must be valid JSON') }
      }

      return submitJob({ type, payload: parsedPayload, options }, uuidv4())
    },
    onSuccess: (job) => {
      qc.invalidateQueries({ queryKey: ['jobs'] })
      navigate(`/jobs/${job.jobId}`)
    },
  })

  function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setPayloadError('')
    mutation.mutate()
  }

  const errorMsg = mutation.error instanceof Error ? mutation.error.message : (mutation.error as any)?.response?.data?.error?.message

  return (
    <div className="p-8 max-w-2xl">
      <div className="mb-5">
        <Link to="/jobs" className="text-sm text-indigo-600 hover:underline">← Jobs</Link>
        <h2 className="text-xl font-semibold mt-1">Submit Job</h2>
      </div>

      <form onSubmit={handleSubmit} className="bg-white rounded-xl border border-gray-200 p-6 space-y-5">
        <Field label="Job Type *">
          <input
            required
            type="text"
            value={type}
            onChange={(e) => setType(e.target.value)}
            placeholder="e.g. email.send"
            className={input}
          />
        </Field>

        <Field label="Payload (JSON) *">
          <textarea
            required
            rows={6}
            value={payload}
            onChange={(e) => setPayload(e.target.value)}
            className={`${input} font-mono text-xs`}
          />
        </Field>

        <div className="grid grid-cols-2 gap-4">
          <Field label="Priority (1–10)">
            <input type="number" min={1} max={10} value={priority} onChange={(e) => setPriority(e.target.value)} className={input} />
          </Field>
          <Field label="Max Attempts (1–10)">
            <input type="number" min={1} max={10} value={maxAttempts} onChange={(e) => setMaxAttempts(e.target.value)} placeholder="Tenant default" className={input} />
          </Field>
        </div>

        <Field label="Schedule At (optional)">
          <input
            type="datetime-local"
            value={scheduledAt}
            onChange={(e) => setScheduledAt(e.target.value)}
            className={input}
          />
        </Field>

        <Field label="Metadata (JSON object, optional)">
          <textarea
            rows={3}
            value={metadataRaw}
            onChange={(e) => setMetadataRaw(e.target.value)}
            placeholder='{"user_id": "u_123"}'
            className={`${input} font-mono text-xs`}
          />
        </Field>

        {errorMsg && <p className="text-sm text-red-600 bg-red-50 p-3 rounded-lg">{errorMsg}</p>}

        <div className="flex gap-3 pt-1">
          <button
            type="submit"
            disabled={mutation.isPending}
            className="bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white px-5 py-2 rounded-lg text-sm font-medium transition-colors"
          >
            {mutation.isPending ? 'Submitting…' : 'Submit Job'}
          </button>
          <Link to="/jobs" className="px-5 py-2 text-sm text-gray-600 hover:text-gray-900 transition-colors">Cancel</Link>
        </div>
      </form>
    </div>
  )
}

const input = 'w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-400'

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <label className="block text-sm font-medium text-gray-700 mb-1">{label}</label>
      {children}
    </div>
  )
}
