import { useQuery } from '@tanstack/react-query'
import { CheckCircle2, History } from 'lucide-react'
import { useState } from 'react'
import type { AttendanceReportPeriod } from '../../api/reports'
import { listAdminAssignmentComments, listCompletedTasks, type CompletedTask } from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { CompletedTaskDetailsBody } from './CompletedTaskDetailsBody'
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
          <CompletedTaskDetailsBody
            adminNote={selected.adminNote}
            archived={selected.archived}
            assignedEmployee={`${selected.assignedEmployeeName} (${selected.assignedEmployeeCode})`}
            commentStatus={comments.isPending ? 'pending' : comments.isError ? 'error' : undefined}
            comments={comments.data?.content ?? []}
            completedAtUtc={selected.completedAtUtc}
            completedByName={selected.completedByName}
            dueOn={selected.effectiveDueOn ?? selected.dueOn}
            extensionRequests={selected.extensionRequests}
            title={selected.taskTitleSnapshot}
            totalWorkedSeconds={selected.totalWorkedSeconds}
          />
        )}
      </Modal>
    </div>
  )
}
