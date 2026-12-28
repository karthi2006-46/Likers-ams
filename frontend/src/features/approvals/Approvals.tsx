import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CheckCircle2,
  ClipboardCheck,
  Clock3,
  FileClock,
  XCircle,
} from 'lucide-react'
import { useState } from 'react'
import {
  decideAdminCorrection,
  listAdminCorrections,
  type CorrectionRequest,
} from '../../api/attendance'
import {
  decideAttendanceExplanation,
  listAdminAttendanceReviews,
  type AttendanceReviewItem,
} from '../../api/attendanceReviews'
import {
  decideExtensionRequest,
  listAdminExtensionRequests,
  type TaskExtension,
} from '../../api/tasks'
import type { AttendanceReportPeriod } from '../../api/reports'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { TextInput, TextareaField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pager } from '../../components/ui/Pager'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { Tabs, TabPanel } from '../../components/ui/Tabs'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, formatWorkday, todayInputValue } from '../../lib/format'

const correctionTypeLabels: Record<string, string> = {
  MISSING_CLOCK_IN: 'Missing sign-in',
  MISSING_CLOCK_OUT: 'Missing sign-out',
  INCORRECT_CLOCK_IN: 'Incorrect sign-in',
  INCORRECT_CLOCK_OUT: 'Incorrect sign-out',
  INCORRECT_BREAK_START: 'Incorrect break start',
  INCORRECT_BREAK_END: 'Incorrect break end',
  INCORRECT_ATTENDANCE_DATE: 'Incorrect attendance date',
}

type DecisionTarget =
  | { kind: 'correction'; item: CorrectionRequest }
  | { kind: 'explanation'; item: AttendanceReviewItem }
  | { kind: 'extension'; item: TaskExtension }

type CorrectionRow = {
  id: string
  typeLabel: string
  workday: string
  status: string
  reason: string
  requestedAt: string
  target: Extract<DecisionTarget, { kind: 'correction' | 'explanation' }>
}

export default function Approvals() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [tab, setTab] = useState<'corrections' | 'extensions'>('corrections')
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [date, setDate] = useState(todayInputValue())
  const [correctionPage, setCorrectionPage] = useState(0)
  const [reviewPage, setReviewPage] = useState(0)
  const [extensionPage, setExtensionPage] = useState(0)
  const [target, setTarget] = useState<DecisionTarget | null>(null)
  const [decision, setDecision] = useState<'APPROVED' | 'REJECTED'>('APPROVED')
  const [reason, setReason] = useState('')
  const [approvedDays, setApprovedDays] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  const corrections = useQuery({
    queryKey: ['approvals', 'corrections', period, date, correctionPage],
    queryFn: () => listAdminCorrections(correctionPage, 100, period, date),
  })
  const reviews = useQuery({
    queryKey: ['approvals', 'reviews', period, date, reviewPage],
    queryFn: () => listAdminAttendanceReviews({ period, date, page: reviewPage, size: 100 }),
  })
  const extensions = useQuery({
    queryKey: ['approvals', 'extensions', period, date, extensionPage],
    queryFn: () => listAdminExtensionRequests(extensionPage, 100, period, date),
  })
  const decide = useMutation<unknown, Error, void>({
    mutationFn: () => {
      if (!target) throw new Error('Nothing is selected.')
      if (target.kind === 'correction') {
        return decideAdminCorrection(target.item.id, decision, reason)
      }
      if (target.kind === 'explanation') {
        if (!target.item.explanation) throw new Error('No explanation is available.')
        return decideAttendanceExplanation(
          target.item.explanation.id,
          decision === 'APPROVED' ? 'ACCEPTED' : 'REJECTED',
          reason,
        )
      }
      return decideExtensionRequest(target.item.id, {
        decision,
        approvedDays: approvedDays ? Number(approvedDays) : null,
        reason,
      })
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['approvals'] }),
        queryClient.invalidateQueries({ queryKey: ['attendance', 'review-summary'] }),
        queryClient.invalidateQueries({ queryKey: ['attendance', 'team'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      ])
      setTarget(null)
      setReason('')
      setApprovedDays('')
      setFormError(null)
      toast({ title: `Request ${decision.toLowerCase()}`, tone: 'success' })
    },
    onError: (error: unknown) => {
      setFormError(responseMessage(error, 'The decision could not be saved.'))
    },
  })

  function openDecision(nextTarget: DecisionTarget, nextDecision: 'APPROVED' | 'REJECTED') {
    setTarget(nextTarget)
    setDecision(nextDecision)
    setReason('')
    setApprovedDays('')
    setFormError(null)
  }

  if (corrections.isPending || reviews.isPending || extensions.isPending) {
    return <PageLoading label="Loading approvals…" />
  }
  if (corrections.isError || reviews.isError || extensions.isError) {
    return (
      <div>
        <PageHeader
          description="Correction and task-extension requests waiting for an admin decision."
          eyebrow="Administration"
          title="Approvals"
        />
        <ErrorState
          description="Approvals could not be loaded. Check your connection and try again."
          onRetry={() => {
            void corrections.refetch()
            void reviews.refetch()
            void extensions.refetch()
          }}
          title="Approvals unavailable"
        />
      </div>
    )
  }

  const correctionItems = corrections.data?.content ?? []
  const reviewItems = reviews.data?.content ?? []
  const extensionItems = extensions.data?.content ?? []
  const correctionRows: CorrectionRow[] = [
    ...correctionItems.map((item) => ({
      id: `correction-${item.id}`,
      typeLabel: 'Correction request',
      workday: item.workday,
      status: item.status,
      reason: item.reason,
      requestedAt: item.requestedAtUtc,
      target: { kind: 'correction' as const, item },
    })),
    ...reviewItems
      .filter((item) => item.explanation)
      .map((item) => ({
        id: `explanation-${item.explanation!.id}`,
        typeLabel: 'Explanation review',
        workday: item.workday,
        status: item.explanation!.decision,
        reason: item.explanation!.reason,
        requestedAt: item.explanation!.createdAtUtc,
        target: { kind: 'explanation' as const, item },
      })),
  ].sort((left, right) => {
    const pending = (status: string) => (status === 'PENDING' ? 0 : 1)
    return pending(left.status) - pending(right.status)
      || right.requestedAt.localeCompare(left.requestedAt)
  })
  const pendingCorrections = correctionRows.filter((item) => item.status === 'PENDING')
  const pendingExtensions = extensionItems.filter((item) => item.status === 'PENDING')

  return (
    <div>
      <PageHeader
        description="Decide employee correction and extension requests. Every decision needs a reason and is audited."
        eyebrow="Administration"
        title="Approvals"
      />

      <Tabs
        ariaLabel="Approval queues"
        onChange={(id) => setTab(id as 'corrections' | 'extensions')}
        tabs={[
          { id: 'corrections', label: `Corrections (${pendingCorrections.length})` },
          { id: 'extensions', label: `Extensions (${pendingExtensions.length})` },
        ]}
        value={tab}
      />

      <div className="mt-4">
        <PeriodFilter
          date={date}
          idPrefix="approvals"
          onDateChange={(value) => {
            setDate(value)
            setCorrectionPage(0)
            setReviewPage(0)
            setExtensionPage(0)
          }}
          onPeriodChange={(value) => {
            setPeriod(value)
            setCorrectionPage(0)
            setReviewPage(0)
            setExtensionPage(0)
          }}
          period={period}
        />
      </div>

      <TabPanel id="corrections">
        {tab === 'corrections' && (
          <div className="space-y-4">
            {correctionItems.length === 0 ? (
              <Card>
                <EmptyState
                  description="Employee correction requests will appear here."
                  icon={FileClock}
                  title="No correction requests"
                />
              </Card>
            ) : (
              correctionItems.map((item) => (
                <Card key={item.id}>
                  <CardHeader
                    action={<StatusBadge status={item.status} />}
                    description={`${formatWorkday(item.workday)} · ${correctionTypeLabels[item.type] ?? item.type} · requested ${formatDateTime(item.requestedAtUtc)}`}
                    icon={Clock3}
                    title={`Correction #${item.id} · ${item.employeeName ?? 'Employee'}`}
                  />
                  <CardBody className="space-y-3">
                    <dl className="grid gap-2 text-[12px] text-slate-600 sm:grid-cols-2">
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Employee</dt>
                        <dd>{item.employeeName ?? '—'} ({item.employeeCode ?? '—'})</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Department</dt>
                        <dd>{item.department ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Request type</dt>
                        <dd>{correctionTypeLabels[item.type] ?? item.type}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Date</dt>
                        <dd>{formatWorkday(item.workday)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Original sign-in</dt>
                        <dd className="tabular">{formatDateTime(item.originalClockInAtUtc ?? null)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested sign-in</dt>
                        <dd className="tabular">{formatDateTime(item.requestedClockInAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Original sign-out</dt>
                        <dd className="tabular">{formatDateTime(item.originalClockOutAtUtc ?? null)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested sign-out</dt>
                        <dd className="tabular">{formatDateTime(item.requestedClockOutAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Original date</dt>
                        <dd>{item.originalWorkday ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested date</dt>
                        <dd>{item.requestedWorkday ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Original break</dt>
                        <dd className="tabular">
                          {formatDateTime(item.originalBreakStartedAtUtc ?? null)} –{' '}
                          {formatDateTime(item.originalBreakEndedAtUtc ?? null)}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested break</dt>
                        <dd className="tabular">
                          {formatDateTime(item.requestedBreakStartedAtUtc)} –{' '}
                          {formatDateTime(item.requestedBreakEndedAtUtc)}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested on</dt>
                        <dd className="tabular">{formatDateTime(item.requestedAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Decided by</dt>
                        <dd>{item.reviewedByName ?? (item.reviewedBy ? `#${item.reviewedBy}` : '—')}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Decided on</dt>
                        <dd className="tabular">{formatDateTime(item.reviewedAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Admin reason</dt>
                        <dd>{item.reviewerReason ?? '—'}</dd>
                      </div>
                    </dl>
                    <div>
                      <p className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Reason</p>
                      <p className="text-[13px] leading-5 text-slate-600">{item.reason}</p>
                    </div>
                    {item.status === 'PENDING' && (
                      <div className="flex flex-wrap gap-2">
                        <Button
                          icon={CheckCircle2}
                          onClick={() => openDecision({ kind: 'correction', item }, 'APPROVED')}
                          size="sm"
                          variant="success"
                        >
                          Approve
                        </Button>
                        <Button
                          icon={XCircle}
                          onClick={() => openDecision({ kind: 'correction', item }, 'REJECTED')}
                          size="sm"
                          variant="danger"
                        >
                          Reject
                        </Button>
                      </div>
                    )}
                  </CardBody>
                </Card>
              ))
            )}
          </div>
        )}
        {tab === 'corrections' && (
          <div className="mt-4 space-y-3">
            <h3 className="text-[13px] font-semibold text-ink">
              Explanation reviews ({reviewItems.filter((item) => item.explanation).length})
            </h3>
            {reviewItems.filter((item) => item.explanation).length === 0 ? (
              <p className="rounded-xl border border-dashed border-slate-200 px-4 py-6 text-center text-[13px] text-muted">
                No explanation reviews in this period.
              </p>
            ) : (
              reviewItems
                .filter((item) => item.explanation)
                .map((item) => (
                  <Card key={`explanation-${item.explanation!.id}`}>
                    <CardHeader
                      action={<StatusBadge status={item.explanation!.decision} />}
                      description={`Explanation review · ${formatWorkday(item.workday)} · ${formatDateTime(item.explanation!.createdAtUtc)}`}
                      icon={Clock3}
                      title={item.employeeName}
                    />
                    <CardBody className="space-y-3">
                      <p className="text-[13px] leading-5 text-slate-600">
                        {item.explanation!.reason}
                      </p>
                      {item.explanation!.decision === 'PENDING' && (
                        <div className="flex flex-wrap gap-2">
                          <Button
                            icon={CheckCircle2}
                            onClick={() =>
                              openDecision({ kind: 'explanation', item }, 'APPROVED')
                            }
                            size="sm"
                            variant="success"
                          >
                            Accept
                          </Button>
                          <Button
                            icon={XCircle}
                            onClick={() =>
                              openDecision({ kind: 'explanation', item }, 'REJECTED')
                            }
                            size="sm"
                            variant="danger"
                          >
                            Reject
                          </Button>
                        </div>
                      )}
                    </CardBody>
                  </Card>
                ))
            )}
            <Pager
              label="explanation reviews"
              onPageChange={setReviewPage}
              page={reviews.data?.page ?? 0}
              size={reviews.data?.size ?? 100}
              totalElements={reviews.data?.totalElements ?? 0}
              totalPages={reviews.data?.totalPages ?? 0}
            />
          </div>
        )}
        {tab === 'corrections' && (
          <Pager
            label="correction requests"
            onPageChange={setCorrectionPage}
            page={corrections.data?.page ?? 0}
            size={corrections.data?.size ?? 100}
            totalElements={corrections.data?.totalElements ?? 0}
            totalPages={corrections.data?.totalPages ?? 0}
          />
        )}
      </TabPanel>

      <TabPanel id="extensions">
        {tab === 'extensions' && (
          <div className="space-y-4">
            {extensionItems.length === 0 ? (
              <Card>
                <EmptyState
                  description="Task extension requests will appear here."
                  icon={ClipboardCheck}
                  title="No extension requests"
                />
              </Card>
            ) : (
              extensionItems.map((item) => (
                <Card key={item.id}>
                  <CardHeader
                    action={<StatusBadge status={item.status} />}
                    description={`Assignment #${item.taskAssignmentId} · ${item.requestedDays} day${item.requestedDays === 1 ? '' : 's'} requested · ${formatDateTime(item.requestedAtUtc)}`}
                    icon={ClipboardCheck}
                    title={`Extension #${item.id} · ${item.employeeName ?? 'Employee'}`}
                  />
                  <CardBody className="space-y-3">
                    <dl className="grid gap-2 text-[12px] text-slate-600 sm:grid-cols-2">
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Employee</dt>
                        <dd>{item.employeeName ?? '—'} ({item.employeeCode ?? '—'})</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Department</dt>
                        <dd>{item.department ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Request type</dt>
                        <dd>Due-date extension</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Task</dt>
                        <dd>{item.taskTitleSnapshot ?? `Assignment #${item.taskAssignmentId}`}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested days</dt>
                        <dd>{item.requestedDays}{item.approvedDays != null ? ` · ${item.approvedDays} approved` : ''}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Effective due date</dt>
                        <dd>{item.effectiveDueOn ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Requested on</dt>
                        <dd className="tabular">{formatDateTime(item.requestedAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Decided by</dt>
                        <dd>{item.reviewedByName ?? '—'}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Decided on</dt>
                        <dd className="tabular">{formatDateTime(item.reviewedAtUtc)}</dd>
                      </div>
                      <div>
                        <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Admin reason</dt>
                        <dd>{item.reviewerReason ?? '—'}</dd>
                      </div>
                    </dl>
                    <div>
                      <p className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-400">Reason</p>
                      <p className="text-[13px] leading-5 text-slate-600">{item.reason}</p>
                    </div>
                    {item.status === 'PENDING' && (
                      <div className="flex flex-wrap gap-2">
                        <Button
                          icon={CheckCircle2}
                          onClick={() => openDecision({ kind: 'extension', item }, 'APPROVED')}
                          size="sm"
                          variant="success"
                        >
                          Approve
                        </Button>
                        <Button
                          icon={XCircle}
                          onClick={() => openDecision({ kind: 'extension', item }, 'REJECTED')}
                          size="sm"
                          variant="danger"
                        >
                          Reject
                        </Button>
                      </div>
                    )}
                  </CardBody>
                </Card>
              ))
            )}
          </div>
        )}
        {tab === 'extensions' && (
          <Pager
            label="extension requests"
            onPageChange={setExtensionPage}
            page={extensions.data?.page ?? 0}
            size={extensions.data?.size ?? 100}
            totalElements={extensions.data?.totalElements ?? 0}
            totalPages={extensions.data?.totalPages ?? 0}
          />
        )}
      </TabPanel>

      <Modal
        description={
          target
            ? target.kind === 'correction'
              ? `Correction #${target.item.id}`
              : target.kind === 'explanation'
                ? `Explanation review for ${target.item.employeeName}`
                : `Extension #${target.item.id}`
            : undefined
        }
        footer={
          <>
            <Button onClick={() => setTarget(null)} variant="secondary">
              Close
            </Button>
            <Button
              disabled={!reason.trim()}
              isLoading={decide.isPending}
              onClick={() => {
                if (!reason.trim()) {
                  setFormError('A reason is required.')
                  return
                }
                decide.mutate()
              }}
              variant={decision === 'APPROVED' ? 'success' : 'danger'}
            >
              {decision === 'APPROVED' ? 'Approve request' : 'Reject request'}
            </Button>
          </>
        }
        onClose={() => setTarget(null)}
        open={target !== null}
        size="md"
        title={decision === 'APPROVED' ? 'Approve request' : 'Reject request'}
      >
        <div className="space-y-4">
          {target?.kind === 'extension' && decision === 'APPROVED' && (
            <TextInput
              hint="Leave empty to approve the requested days."
              id="approved-days"
              label="Approved days"
              min={1}
              onChange={(event) => setApprovedDays(event.target.value)}
              type="number"
              value={approvedDays}
            />
          )}
          <TextareaField
            id="decision-reason"
            label="Reason"
            onChange={(event) => setReason(event.target.value)}
            required
            value={reason}
          />
          {formError && (
            <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
              {formError}
            </p>
          )}
        </div>
      </Modal>
    </div>
  )
}
