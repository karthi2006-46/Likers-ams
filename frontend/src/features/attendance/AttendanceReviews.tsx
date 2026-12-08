import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import type { AuthenticatedUser } from '../../api/auth'
import {
  correctAttendance,
  decideAttendanceExplanation,
  listAdminAttendanceReviews,
  listMyAttendanceReviews,
  submitAttendanceExplanation,
  type AttendanceReviewItem,
} from '../../api/attendanceReviews'

const fieldClass = 'min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none focus:border-primary focus:ring-4 focus:ring-indigo-100'

export default function AttendanceReviews({ role }: { role: AuthenticatedUser['role'] }) {
  const isAdmin = role === 'ADMIN'
  const reviews = useQuery({
    queryKey: ['attendance', 'reviews', isAdmin ? 'admin' : 'mine'],
    queryFn: isAdmin ? listAdminAttendanceReviews : listMyAttendanceReviews,
  })

  if (reviews.isPending) return <p className="py-12 text-center text-sm text-muted" role="status">Loading attendance reviews…</p>
  if (reviews.isError || !reviews.data) {
    return (
      <section>
        <PageHeading isAdmin={isAdmin} />
        <p className="mt-5 rounded-lg border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800" role="alert">
          Attendance reviews could not be loaded.
          <button className="ml-3 font-semibold underline" onClick={() => void reviews.refetch()} type="button">Retry</button>
        </p>
      </section>
    )
  }

  return (
    <section>
      <PageHeading isAdmin={isAdmin} />
      {reviews.data.content.length === 0
        ? <p className="mt-6 rounded-xl border border-border bg-slate-50 p-8 text-center text-sm text-muted">No attendance records are awaiting review.</p>
        : <div className="mt-6 space-y-4">
          {reviews.data.content.map((item) => <ReviewCard item={item} isAdmin={isAdmin} key={item.attendanceSessionId} />)}
        </div>}
    </section>
  )
}

function ReviewCard({ item, isAdmin }: { item: AttendanceReviewItem; isAdmin: boolean }) {
  const queryClient = useQueryClient()
  const [explanation, setExplanation] = useState('')
  const [supportingNote, setSupportingNote] = useState('')
  const [decisionReason, setDecisionReason] = useState('')
  const [correctionIn, setCorrectionIn] = useState(toDateTimeLocal(item.clockInAtUtc))
  const [correctionOut, setCorrectionOut] = useState(toDateTimeLocal(item.clockOutAtUtc ?? ''))
  const [correctionReason, setCorrectionReason] = useState('')
  const [error, setError] = useState<string | null>(null)

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['attendance', 'reviews'] }),
      queryClient.invalidateQueries({ queryKey: ['attendance', 'review-summary'] }),
      queryClient.invalidateQueries({ queryKey: ['attendance', 'history'] }),
      queryClient.invalidateQueries({ queryKey: ['attendance', 'team'] }),
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
    ])
  }
  const submit = useMutation({
    mutationFn: () => submitAttendanceExplanation(item.attendanceSessionId, {
      reason: explanation,
      supportingNote: supportingNote || null,
    }),
    onSuccess: async () => {
      setError(null)
      setExplanation('')
      setSupportingNote('')
      await refresh()
    },
    onError: () => setError('Your explanation could not be submitted. Refresh and try again.'),
  })
  const decision = useMutation({
    mutationFn: (value: 'ACCEPTED' | 'REJECTED') => {
      if (!item.explanation) throw new Error('No employee explanation is available.')
      return decideAttendanceExplanation(item.explanation.id, value, decisionReason)
    },
    onSuccess: async () => {
      setError(null)
      await refresh()
    },
    onError: () => setError('The review decision could not be saved.'),
  })
  const correction = useMutation({
    mutationFn: () => correctAttendance(item.attendanceSessionId, {
      clockInAtUtc: toUtcDateTime(correctionIn),
      clockOutAtUtc: toUtcDateTime(correctionOut),
      reason: correctionReason,
    }),
    onSuccess: async () => {
      setError(null)
      setCorrectionReason('')
      await refresh()
    },
    onError: () => setError('The correction was rejected. Verify the UTC times contain every completed break.'),
  })

  function submitExplanation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    submit.mutate()
  }

  function submitCorrection(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    correction.mutate()
  }

  return (
    <article className="rounded-xl border border-border p-5">
      <header className="flex flex-wrap justify-between gap-3">
        <div>
          <h2 className="font-semibold">{isAdmin ? `${item.employeeName} · ${item.employeeCode}` : `Attendance for ${item.workday}`}</h2>
          <p className="mt-1 text-sm text-muted">{item.workday} · {formatUtc(item.clockInAtUtc)}–{item.clockOutAtUtc ? formatUtc(item.clockOutAtUtc) : 'Open'}</p>
        </div>
        <span className="h-fit rounded-full bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-800">Needs review</span>
      </header>
      <p className="mt-4 rounded-lg bg-slate-50 p-3 text-sm">{item.reviewReason}</p>

      {isAdmin ? (
        <div className="mt-4 space-y-4">
          {item.explanation ? (
            <section className="rounded-lg border border-border p-4">
              <h3 className="text-sm font-semibold">Employee explanation</h3>
              <p className="mt-2 text-sm">{item.explanation.reason}</p>
              {item.explanation.supportingNote && <p className="mt-2 text-sm text-muted">{item.explanation.supportingNote}</p>}
              <p className="mt-2 text-xs text-muted">Status: {item.explanation.decision}</p>
              {item.explanation.decision === 'PENDING' && (
                <form className="mt-4 space-y-3" onSubmit={(event) => event.preventDefault()}>
                  <label className="block text-sm font-medium">
                    Decision reason
                    <textarea className={`${fieldClass} mt-1.5 min-h-20 py-2`} maxLength={1000} onChange={(event) => setDecisionReason(event.target.value)} required value={decisionReason} />
                  </label>
                  <div className="flex flex-wrap gap-3">
                    <button className="min-h-10 rounded-lg bg-emerald-700 px-4 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50" disabled={decision.isPending || !decisionReason.trim()} onClick={() => decision.mutate('ACCEPTED')} type="button">Accept explanation</button>
                    <button className="min-h-10 rounded-lg bg-rose-700 px-4 text-sm font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50" disabled={decision.isPending || !decisionReason.trim()} onClick={() => decision.mutate('REJECTED')} type="button">Reject explanation</button>
                  </div>
                </form>
              )}
            </section>
          ) : <p className="text-sm text-muted">Waiting for the employee to submit an explanation.</p>}

          <form className="grid gap-3 rounded-lg border border-border p-4 sm:grid-cols-2" onSubmit={submitCorrection}>
            <h3 className="font-semibold sm:col-span-2">Correct attendance timestamps (UTC)</h3>
            <label className="text-sm font-medium">
              Clock in (UTC)
              <input className={`${fieldClass} mt-1.5`} onChange={(event) => setCorrectionIn(event.target.value)} required type="datetime-local" value={correctionIn} />
            </label>
            <label className="text-sm font-medium">
              Clock out (UTC)
              <input className={`${fieldClass} mt-1.5`} min={correctionIn || undefined} onChange={(event) => setCorrectionOut(event.target.value)} required type="datetime-local" value={correctionOut} />
            </label>
            <label className="text-sm font-medium sm:col-span-2">
              Correction reason
              <input className={`${fieldClass} mt-1.5`} maxLength={1000} onChange={(event) => setCorrectionReason(event.target.value)} required value={correctionReason} />
            </label>
            <button className="min-h-10 w-fit rounded-lg border border-border px-4 text-sm font-semibold" disabled={correction.isPending} type="submit">
              {correction.isPending ? 'Saving…' : 'Save correction'}
            </button>
          </form>
        </div>
      ) : item.explanation?.decision === 'PENDING' ? (
        <p className="mt-4 rounded-lg border border-indigo-100 bg-indigo-50 p-4 text-sm text-indigo-900" role="status">Your explanation is awaiting an Admin decision.</p>
      ) : (
        <form className="mt-4 space-y-3" onSubmit={submitExplanation}>
          <label className="block text-sm font-medium">
            Explanation
            <textarea className={`${fieldClass} mt-1.5 min-h-20 py-2`} maxLength={1000} onChange={(event) => setExplanation(event.target.value)} required value={explanation} />
          </label>
          <label className="block text-sm font-medium">
            Supporting note (optional)
            <textarea className={`${fieldClass} mt-1.5 min-h-16 py-2`} maxLength={4000} onChange={(event) => setSupportingNote(event.target.value)} value={supportingNote} />
          </label>
          <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white" disabled={submit.isPending} type="submit">
            {submit.isPending ? 'Submitting…' : 'Submit explanation'}
          </button>
        </form>
      )}
      {error && <p className="mt-4 rounded-lg border border-rose-200 bg-rose-50 p-3 text-sm text-rose-800" role="alert">{error}</p>}
    </article>
  )
}

function PageHeading({ isAdmin }: { isAdmin: boolean }) {
  return (
    <header>
      <p className="text-xs font-semibold uppercase tracking-wide text-primary">{isAdmin ? 'Admin review' : 'Your attendance'}</p>
      <h1 className="mt-1 text-2xl font-semibold">{isAdmin ? 'Attendance review queue' : 'Attendance explanations'}</h1>
      <p className="mt-2 text-sm text-muted">{isAdmin
        ? 'Review employee explanations and preserve any timestamp correction with its reason.'
        : 'Submit an explanation for a record flagged by an administrator. This does not change attendance.'}</p>
    </header>
  )
}

function toDateTimeLocal(value: string) {
  return value ? value.slice(0, 16) : ''
}

function toUtcDateTime(value: string) {
  return `${value}:00`
}

function formatUtc(value: string) {
  return `${value.replace('T', ' ')} UTC`
}
