import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  AlertTriangle,
  CalendarDays,
  CheckCircle2,
  ClipboardCheck,
  Clock3,
  MessageSquareText,
  ShieldCheck,
  XCircle,
} from 'lucide-react'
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
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { TextInput, TextareaField } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatWorkday } from '../../lib/format'

export default function AttendanceReviews({ role }: { role: AuthenticatedUser['role'] }) {
  const isAdmin = role === 'ADMIN'
  const reviews = useQuery({
    queryKey: ['attendance', 'reviews', isAdmin ? 'admin' : 'mine'],
    queryFn: isAdmin ? listAdminAttendanceReviews : listMyAttendanceReviews,
  })

  if (reviews.isPending) return <PageLoading label="Loading attendance reviews…" />
  if (reviews.isError || !reviews.data) {
    return (
      <div>
        <PageHeader
          description={
            isAdmin
              ? 'Review employee explanations and preserve any timestamp correction with its reason.'
              : 'Submit explanations for records flagged by an administrator.'
          }
          eyebrow={isAdmin ? 'Admin review' : 'My time'}
          title={isAdmin ? 'Attendance review queue' : 'Attendance explanations'}
        />
        <ErrorState
          description="Attendance reviews could not be loaded. Check your connection and try again."
          onRetry={() => void reviews.refetch()}
          retryLabel="Retry"
          title="Reviews unavailable"
        />
      </div>
    )
  }

  const items = reviews.data.content
  const waiting = items.filter((item) => !item.explanation).length
  const pendingDecision = items.filter((item) => item.explanation?.decision === 'PENDING').length
  const decided = items.length - waiting - pendingDecision

  return (
    <div>
      <PageHeader
        description={
          isAdmin
            ? 'Review employee explanations and preserve every timestamp correction with a recorded reason.'
            : 'Submit an explanation for a record flagged by an administrator. Submitting an explanation does not change attendance.'
        }
        eyebrow={isAdmin ? 'Admin review' : 'My time'}
        meta={
          <>
            <StatusBadge status="PENDING" label={`${items.length} awaiting review`} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <ShieldCheck aria-hidden="true" className="size-3.5 text-slate-400" />
              {isAdmin ? 'Admin decision required' : 'Read-only attendance'}
            </span>
          </>
        }
        title={isAdmin ? 'Attendance review queue' : 'Attendance explanations'}
      />

      <section aria-label="Review summary" className="mb-5 grid gap-4 sm:grid-cols-3">
        <DashboardStatCard
          detail="Flagged sessions"
          icon={AlertTriangle}
          label="Total reviews"
          tone="warning"
          value={String(items.length)}
        />
        <DashboardStatCard
          detail={isAdmin ? 'Waiting for employee explanations' : 'Waiting for admin decision'}
          icon={Clock3}
          label="Pending"
          tone="info"
          value={String(isAdmin ? waiting : pendingDecision)}
        />
        <DashboardStatCard
          detail="Explanations with a recorded decision"
          icon={CheckCircle2}
          label="Decided"
          tone="success"
          value={String(decided)}
        />
      </section>

      {items.length === 0 ? (
        <Card>
          <EmptyState
            description={
              isAdmin
                ? 'When an administrator flags a completed session, it appears here for review.'
                : 'If an administrator flags one of your attendance records, it will appear here.'
            }
            icon={ClipboardCheck}
            title="No attendance records are awaiting review"
          />
        </Card>
      ) : (
        <div className="space-y-4">
          {items.map((item) => (
            <ReviewCard isAdmin={isAdmin} item={item} key={item.attendanceSessionId} />
          ))}
        </div>
      )}

      <p className="mt-5 rounded-xl border border-sky-200 bg-sky-50/70 px-4 py-3 text-xs leading-5 text-sky-900">
        <span className="font-semibold">Why this is read-only:</span> an explanation never changes
        clock times. Only an administrator correction, saved with a reason, updates the session and
        appears in the audit log.
      </p>
    </div>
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
    mutationFn: () =>
      submitAttendanceExplanation(item.attendanceSessionId, {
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
    mutationFn: () =>
      correctAttendance(item.attendanceSessionId, {
        clockInAtUtc: toUtcDateTime(correctionIn),
        clockOutAtUtc: toUtcDateTime(correctionOut),
        reason: correctionReason,
      }),
    onSuccess: async () => {
      setError(null)
      setCorrectionReason('')
      await refresh()
    },
    onError: () =>
      setError(
        'The correction was rejected. Verify the UTC times contain every completed break.',
      ),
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
    <Card>
      <CardHeader
        action={<StatusBadge status="PENDING" label="Needs review" />}
        description={
          <span className="inline-flex flex-wrap items-center gap-x-3 gap-y-1">
            <span className="inline-flex items-center gap-1.5">
              <CalendarDays aria-hidden="true" className="size-3.5 text-slate-400" />
              {formatWorkday(item.workday)}
            </span>
            <span className="inline-flex items-center gap-1.5 tabular">
              <Clock3 aria-hidden="true" className="size-3.5 text-slate-400" />
              {formatUtc(item.clockInAtUtc)} –{' '}
              {item.clockOutAtUtc ? formatUtc(item.clockOutAtUtc) : 'Open'}
            </span>
          </span>
        }
        icon={isAdmin ? ShieldCheck : MessageSquareText}
        title={isAdmin ? `${item.employeeName} · ${item.employeeCode}` : `Attendance for ${formatWorkday(item.workday)}`}
      />
      <CardBody className="space-y-4">
        <div className="rounded-xl border border-amber-200 bg-amber-50/80 px-4 py-3">
          <p className="inline-flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-[0.08em] text-amber-800">
            <AlertTriangle aria-hidden="true" className="size-3.5" />
            Review reason
          </p>
          <p className="mt-1 text-[13px] leading-5 text-amber-900">{item.reviewReason}</p>
        </div>

        {isAdmin ? (
          <div className="grid gap-4 xl:grid-cols-2">
            <section className="rounded-xl border border-slate-200 p-4" aria-label="Employee explanation">
              <h3 className="text-[13px] font-semibold text-ink">Employee explanation</h3>
              {item.explanation ? (
                <>
                  <p className="mt-2 text-[13px] leading-5 text-slate-700">
                    {item.explanation.reason}
                  </p>
                  {item.explanation.supportingNote && (
                    <p className="mt-2 rounded-lg bg-slate-50 px-3 py-2 text-[12px] leading-5 text-slate-600">
                      {item.explanation.supportingNote}
                    </p>
                  )}
                  <div className="mt-2">
                    <StatusBadge status={item.explanation.decision} />
                  </div>
                  {item.explanation.decision === 'PENDING' && (
                    <form
                      className="mt-4 space-y-3 border-t border-slate-100 pt-4"
                      onSubmit={(event) => event.preventDefault()}
                    >
                      <TextareaField
                        id={`decision-reason-${item.attendanceSessionId}`}
                        label="Decision reason"
                        maxLength={1000}
                        onChange={(event) => setDecisionReason(event.target.value)}
                        required
                        value={decisionReason}
                      />
                      <div className="flex flex-wrap gap-2">
                        <Button
                          disabled={decision.isPending || !decisionReason.trim()}
                          icon={CheckCircle2}
                          onClick={() => decision.mutate('ACCEPTED')}
                          size="sm"
                          type="button"
                          variant="success"
                        >
                          Accept explanation
                        </Button>
                        <Button
                          disabled={decision.isPending || !decisionReason.trim()}
                          icon={XCircle}
                          onClick={() => decision.mutate('REJECTED')}
                          size="sm"
                          type="button"
                          variant="danger"
                        >
                          Reject explanation
                        </Button>
                      </div>
                    </form>
                  )}
                </>
              ) : (
                <p className="mt-2 rounded-lg border border-dashed border-slate-200 px-3.5 py-6 text-center text-[13px] text-muted">
                  Waiting for the employee to submit an explanation.
                </p>
              )}
            </section>

            <form
              className="rounded-xl border border-slate-200 p-4"
              onSubmit={submitCorrection}
              aria-label="Correct attendance"
            >
              <h3 className="text-[13px] font-semibold text-ink">
                Correct attendance timestamps (UTC)
              </h3>
              <div className="mt-3 grid gap-3 sm:grid-cols-2">
                <TextInput
                  id={`correction-in-${item.attendanceSessionId}`}
                  label="Clock in (UTC)"
                  onChange={(event) => setCorrectionIn(event.target.value)}
                  required
                  type="datetime-local"
                  value={correctionIn}
                />
                <TextInput
                  id={`correction-out-${item.attendanceSessionId}`}
                  label="Clock out (UTC)"
                  min={correctionIn || undefined}
                  onChange={(event) => setCorrectionOut(event.target.value)}
                  required
                  type="datetime-local"
                  value={correctionOut}
                />
              </div>
              <TextInput
                containerClassName="mt-3"
                id={`correction-reason-${item.attendanceSessionId}`}
                label="Correction reason"
                maxLength={1000}
                onChange={(event) => setCorrectionReason(event.target.value)}
                required
                value={correctionReason}
              />
              <Button
                className="mt-3"
                disabled={correction.isPending}
                isLoading={correction.isPending}
                size="sm"
                type="submit"
                variant="secondary"
              >
                Save correction
              </Button>
              <p className="mt-2 text-[11px] leading-5 text-slate-500">
                Clock times are entered and stored in UTC. The correction is recorded in the audit
                log with its reason.
              </p>
            </form>
          </div>
        ) : item.explanation?.decision === 'PENDING' ? (
          <p
            className="rounded-xl border border-brand-200 bg-brand-50 px-4 py-3 text-[13px] leading-5 text-brand-900"
            role="status"
          >
            Your explanation is awaiting an admin decision.
          </p>
        ) : (
          <form className="space-y-3" onSubmit={submitExplanation}>
            <TextareaField
              data-autofocus
              id={`explanation-${item.attendanceSessionId}`}
              label="Explanation"
              maxLength={1000}
              onChange={(event) => setExplanation(event.target.value)}
              placeholder="Describe why this attendance record needs review"
              required
              value={explanation}
            />
            <TextareaField
              id={`supporting-note-${item.attendanceSessionId}`}
              label="Supporting note (optional)"
              maxLength={4000}
              onChange={(event) => setSupportingNote(event.target.value)}
              placeholder="Add any supporting context"
              value={supportingNote}
            />
            <Button
              isLoading={submit.isPending}
              type="submit"
              variant="primary"
            >
              Submit explanation
            </Button>
          </form>
        )}

        {error && (
          <p
            className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-[13px] text-red-800"
            role="alert"
          >
            {error}
          </p>
        )}
      </CardBody>
    </Card>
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
