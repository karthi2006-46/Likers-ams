import { useQuery } from '@tanstack/react-query'
import { CheckCircle2, Clock3, History, MessageSquare } from 'lucide-react'
import { useState } from 'react'
import type { AttendanceReportPeriod } from '../../api/reports'
import { listAdminAssignmentComments, listCompletedTasks, type CompletedTask } from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateTime, formatDuration, formatShortDate, todayInputValue } from '../../lib/format'

export default function CompletedTasks() {
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [periodDate, setPeriodDate] = useState(todayInputValue())
  const [selected, setSelected] = useState<CompletedTask | null>(null)

  const completed = useQuery({
    queryKey: ['tasks', 'completed', period, periodDate],
    queryFn: () => listCompletedTasks({ period, date: periodDate }),
  })
  const comments = useQuery({
    queryKey: ['tasks', 'assignment-comments', selected?.assignmentId],
    queryFn: () => listAdminAssignmentComments(selected!.assignmentId),
    enabled: selected !== null,
  })

  if (completed.isPending) {
    return <PageLoading label="Loading completed tasks…" />
  }

  const records = completed.data?.content ?? []

  return (
    <div>
      <PageHeader
        description="Read-only history of completed assignments, including legacy archived tasks and extension decisions."
        eyebrow="Work planning"
        meta={<StatusBadge status="COMPLETED" label={`${records.length} completed`} />}
        title="Completed"
      />

      <Card>
        <CardHeader
          description="Select a period to inspect completed work. No actions can be taken from this screen."
          icon={CheckCircle2}
          title="Completed tasks"
        />
        <CardBody className="space-y-4">
          <PeriodFilter
            date={periodDate}
            idPrefix="completed-period"
            includeYearly
            onDateChange={setPeriodDate}
            onPeriodChange={setPeriod}
            period={period}
          />

          {completed.isError ? (
            <ErrorState
              description="Completed tasks could not be loaded. Check your connection and try again."
              onRetry={() => void completed.refetch()}
              retryLabel="Retry"
              title="Completed tasks unavailable"
            />
          ) : records.length === 0 ? (
            <EmptyState
              description="Nothing was completed in the selected period."
              icon={CheckCircle2}
              title="No completed tasks"
            />
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
              {records.map((row) => (
                <li
                  className="flex flex-wrap items-start justify-between gap-3 px-4 py-3"
                  key={row.assignmentId}
                >
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="text-[13px] font-semibold text-ink">{row.taskTitleSnapshot}</p>
                      <StatusBadge status="COMPLETED" label="Completed" />
                      {row.archived && <Badge tone="neutral">Legacy archived</Badge>}
                    </div>
                    <p className="mt-1 text-[12px] text-slate-600">
                      {row.assignedEmployeeName} ({row.assignedEmployeeCode}) · due{' '}
                      {row.effectiveDueOn
                        ? formatShortDate(row.effectiveDueOn)
                        : row.dueOn
                          ? formatShortDate(row.dueOn)
                          : 'No due date'}{' '}
                      · completed {formatDateTime(row.completedAtUtc)}
                      {row.completedByName ? ` by ${row.completedByName}` : ' · no admin recorded'}
                      {' · '}
                      <span className="font-semibold tabular">
                        {formatDuration(row.totalWorkedSeconds)}
                      </span>{' '}
                      tracked
                    </p>
                    {row.adminNote && (
                      <p className="mt-1 text-[11px] leading-4 text-amber-700">
                        Admin note: {row.adminNote}
                      </p>
                    )}
                  </div>
                  <Button
                    icon={History}
                    onClick={() => setSelected(row)}
                    size="sm"
                    variant="ghost"
                  >
                    Details
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </CardBody>
      </Card>

      <Modal
        onClose={() => setSelected(null)}
        open={selected !== null}
        size="lg"
        title="Completed task details"
      >
        {selected && (
          <div className="space-y-4 text-[13px] text-slate-600">
            <div>
              <p className="font-semibold text-ink">{selected.taskTitleSnapshot}</p>
              <div className="mt-1 flex flex-wrap items-center gap-2">
                <StatusBadge status="COMPLETED" label="Completed" />
                {selected.archived && <Badge tone="neutral">Legacy archived</Badge>}
              </div>
            </div>

            <dl className="grid gap-2 sm:grid-cols-2">
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Assigned employee
                </dt>
                <dd>
                  {selected.assignedEmployeeName} ({selected.assignedEmployeeCode})
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Due date
                </dt>
                <dd>
                  {selected.effectiveDueOn
                    ? formatShortDate(selected.effectiveDueOn)
                    : selected.dueOn
                      ? formatShortDate(selected.dueOn)
                      : 'No due date'}
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Completed at
                </dt>
                <dd>{formatDateTime(selected.completedAtUtc)}</dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Completed by
                </dt>
                <dd>{selected.completedByName ?? 'No admin recorded'}</dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Total tracked time
                </dt>
                <dd className="font-semibold tabular">
                  {formatDuration(selected.totalWorkedSeconds)}
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Admin note
                </dt>
                <dd>{selected.adminNote ?? 'None'}</dd>
              </div>
            </dl>

            <div className="border-t border-slate-100 pt-3">
              <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                <Clock3 aria-hidden="true" className="size-3.5" />
                Extension request history
              </p>
              {selected.extensionRequests.length === 0 ? (
                <p className="mt-1 text-[12px] text-slate-500">No extension requests.</p>
              ) : (
                <ul className="mt-2 space-y-2">
                  {selected.extensionRequests.map((request) => (
                    <li
                      className="rounded-xl border border-slate-200 px-3 py-2 text-[12px]"
                      key={request.id}
                    >
                      <div className="flex flex-wrap items-center gap-2">
                        <StatusBadge status={request.status} />
                        <span className="text-[11px] text-slate-500">
                          Requested {formatDateTime(request.requestedAtUtc)}
                          {request.reviewedAtUtc
                            ? ` · decided ${formatDateTime(request.reviewedAtUtc)}`
                            : ''}
                        </span>
                      </div>
                      <p className="mt-1">{request.reason}</p>
                      {request.reviewerReason && (
                        <p className="mt-0.5 text-[11px] text-slate-500">
                          Reviewer: {request.reviewerReason}
                        </p>
                      )}
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="border-t border-slate-100 pt-3">
              <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                <MessageSquare aria-hidden="true" className="size-3.5" />
                Comments
              </p>
              {comments.isPending ? (
                <p className="mt-1 text-[12px] text-slate-500" role="status">
                  Loading comments…
                </p>
              ) : comments.isError ? (
                <p className="mt-1 text-[12px] text-red-700" role="alert">
                  Comments could not be loaded.
                </p>
              ) : (comments.data?.content.length ?? 0) === 0 ? (
                <p className="mt-1 text-[12px] text-slate-500">No comments recorded.</p>
              ) : (
                <ul className="mt-1 space-y-1.5">
                  {comments.data?.content.map((comment) => (
                    <li key={comment.id}>
                      <span className="font-semibold text-slate-700">{comment.employeeName}</span>{' '}
                      <span className="text-[11px] text-slate-400">
                        {formatDateTime(comment.createdAtUtc)}
                      </span>
                      <p>{comment.commentText}</p>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        )}
      </Modal>
    </div>
  )
}
