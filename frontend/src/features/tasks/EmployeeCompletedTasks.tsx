import { useQuery } from '@tanstack/react-query'
import { CheckCircle2 } from 'lucide-react'
import { useState } from 'react'
import type { AttendanceReportPeriod } from '../../api/reports'
import { getMyCompletedTaskDetails, listMyCompletedTasks } from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateTime, formatDuration, formatShortDate, todayInputValue } from '../../lib/format'
import { isNotFound, responseMessage } from '../../lib/errors'
import { CompletedTaskDetailsBody } from './CompletedTaskDetailsBody'

/** Read-only completed task history for the signed-in employee. */
export default function EmployeeCompletedTasks() {
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [periodDate, setPeriodDate] = useState(todayInputValue())
  const [selectedId, setSelectedId] = useState<number | null>(null)

  const completed = useQuery({
    queryKey: ['employee', 'tasks', 'completed', period, periodDate],
    queryFn: () => listMyCompletedTasks({ period, date: periodDate }),
  })
  const details = useQuery({
    queryKey: ['employee', 'tasks', 'completed-details', selectedId],
    queryFn: () => getMyCompletedTaskDetails(selectedId!),
    enabled: selectedId !== null,
  })

  if (completed.isPending) {
    return <PageLoading label="Loading completed tasks…" />
  }

  const records = completed.data?.content ?? []

  return (
    <div>
      <PageHeader
        description="Read-only history of your completed assignments, including admin feedback and extension decisions."
        eyebrow="My time"
        meta={<StatusBadge status="COMPLETED" label={`${records.length} completed`} />}
        title="Completed"
      />

      <Card>
        <CardHeader
          description="Select a period to inspect your completed work. No actions can be taken from this screen."
          icon={CheckCircle2}
          title="Completed tasks"
        />
        <CardBody className="space-y-4">
          <PeriodFilter
            date={periodDate}
            idPrefix="employee-completed-period"
            includeYearly
            onDateChange={setPeriodDate}
            onPeriodChange={setPeriod}
            period={period}
          />

          {completed.isError ? (
            <ErrorState
              description={responseMessage(completed.error, 'Please try again.')}
              onRetry={() => void completed.refetch()}
              retryLabel="Retry"
              title="Completed tasks unavailable"
            />
          ) : records.length === 0 ? (
            <EmptyState
              description="Try another period or anchor date."
              icon={CheckCircle2}
              title="No completed tasks in this period"
            />
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
              {records.map((row) => (
                <li key={row.assignmentId}>
                  <button
                    className="flex w-full flex-wrap items-start justify-between gap-3 px-4 py-3 text-left transition hover:bg-slate-50"
                    onClick={() => setSelectedId(row.assignmentId)}
                    type="button"
                  >
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-[13px] font-semibold text-ink">{row.taskTitle}</span>
                        <StatusBadge status="COMPLETED" label="Completed" />
                        {row.archived && <Badge tone="neutral">Legacy archived</Badge>}
                      </div>
                      <p className="mt-1 text-[12px] text-slate-600">
                        {row.projectName ?? 'No project'} · {row.priority} · due{' '}
                        {row.dueOn ? formatShortDate(row.dueOn) : 'No due date'} · completed{' '}
                        {formatDateTime(row.completedAtUtc)}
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
                  </button>
                </li>
              ))}
            </ul>
          )}
        </CardBody>
      </Card>

      <Modal
        onClose={() => setSelectedId(null)}
        open={selectedId !== null}
        size="lg"
        title="Completed task details"
      >
        {details.isPending ? (
          <p className="text-[13px] text-slate-500" role="status">
            Loading details…
          </p>
        ) : isNotFound(details.error) ? (
          <ErrorState
            description="This completed task is not available or does not belong to you."
            title="Completed task not found"
          />
        ) : details.isError ? (
          <ErrorState
            description={responseMessage(details.error, 'Please try again.')}
            onRetry={() => void details.refetch()}
            retryLabel="Retry"
            title="Completed task details unavailable"
          />
        ) : details.data ? (
          <EmployeeCompletedDetailsBody details={details.data} />
        ) : null}
      </Modal>
    </div>
  )
}

function EmployeeCompletedDetailsBody({
  details,
}: {
  details: Awaited<ReturnType<typeof getMyCompletedTaskDetails>>
}) {
  const { task, comments, timerSegments } = details
  return (
    <CompletedTaskDetailsBody
      adminNote={task.adminNote}
      archived={task.archived}
      comments={comments}
      completedAtUtc={task.completedAtUtc}
      completedByName={task.completedByName}
      description={task.description}
      dueOn={task.dueOn}
      extensionRequests={task.extensionRequests}
      timerSegments={timerSegments}
      title={task.taskTitle}
      totalWorkedSeconds={task.totalWorkedSeconds}
    />
  )
}
