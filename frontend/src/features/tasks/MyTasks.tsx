import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  AlertTriangle,
  CheckCircle2,
  CheckSquare,
  CircleDot,
  Clock3,
  History,
  ListChecks,
  Play,
  Square,
  Timer,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { getTodayAttendance } from '../../api/attendance'
import {
  getActiveTaskTimer,
  listAssignmentTimers,
  listMyExtensionRequests,
  listMyTaskAssignments,
  requestTaskExtension,
  startTaskTimer,
  stopTaskTimer,
  updateMyTaskStatus,
  type TaskAssignment,
  type TaskAssignmentStatus,
} from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { TextInput, TextareaField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import { formatDuration, formatShortDate, formatTimestamp } from '../../lib/format'
import { useLiveSeconds } from '../../lib/serverTime'

const statuses: TaskAssignmentStatus[] = [
  'TODO',
  'IN_PROGRESS',
  'ON_HOLD',
  'DONE',
  'CANCELLED',
  'BLOCKED',
]

const statusLabels: Record<TaskAssignmentStatus, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  ON_HOLD: 'On hold',
  DONE: 'Done',
  CANCELLED: 'Cancelled',
  BLOCKED: 'Blocked',
}

const statusOptions = [
  { label: 'All tasks', value: 'ALL' },
  { label: 'Open', value: 'OPEN' },
  { label: 'Overdue', value: 'OVERDUE' },
  ...statuses.map((status) => ({ label: statusLabels[status], value: status })),
]

export default function MyTasks() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState('ALL')
  const [extensionTask, setExtensionTask] = useState<TaskAssignment | null>(null)
  const [extensionDays, setExtensionDays] = useState('1')
  const [extensionReason, setExtensionReason] = useState('')
  const [timersTask, setTimersTask] = useState<TaskAssignment | null>(null)

  const attendance = useQuery({
    queryKey: ['attendance', 'today'],
    queryFn: getTodayAttendance,
  })
  const tasks = useQuery({
    queryKey: ['tasks', 'mine'],
    queryFn: listMyTaskAssignments,
  })
  const timer = useQuery({
    queryKey: ['task-timer', 'active'],
    queryFn: getActiveTaskTimer,
  })
  const extensions = useQuery({
    queryKey: ['tasks', 'extensions'],
    queryFn: listMyExtensionRequests,
  })
  const timers = useQuery({
    queryKey: ['tasks', 'timers', timersTask?.id],
    queryFn: () => listAssignmentTimers(timersTask!.id),
    enabled: timersTask != null,
  })

  const liveTimerSeconds = useLiveSeconds(timer.data?.durationSeconds ?? 0, timer.data != null)
  const timezone = attendance.data?.timezoneId

  const statusChange = useMutation({
    mutationFn: ({ id, status }: { id: number; status: TaskAssignmentStatus }) =>
      updateMyTaskStatus(id, status),
    onSuccess: async (updated) => {
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] })
      toast({
        title: 'Task status updated',
        description: `${updated.taskTitleSnapshot} is now ${statusLabels[updated.status].toLowerCase()}.`,
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Status could not be updated',
        description: responseMessage(error, 'Refresh the task list and try again.'),
        tone: 'error',
      })
    },
  })

  const timerChange = useMutation({
    mutationFn: async ({ assignmentId }: { assignmentId?: number }) => {
      if (assignmentId !== undefined) return startTaskTimer(assignmentId)
      if (!timer.data) throw new Error('There is no active task timer to stop.')
      return stopTaskTimer(timer.data.id)
    },
    onSuccess: async (result) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['task-timer', 'active'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'timers'] }),
      ])
      toast({
        title: result.endedAtUtc ? 'Timer stopped' : 'Timer started',
        description: result.endedAtUtc
          ? `Recorded time saved${result.endReasonLabel ? ` · ${result.endReasonLabel}` : ''}.`
          : 'Time is now tracked for the selected assignment.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Timer action failed',
        description: responseMessage(
          error,
          'You can only track a timer while working, with no other timer active.',
        ),
        tone: 'error',
      })
    },
  })

  const extensionRequest = useMutation({
    mutationFn: () =>
      requestTaskExtension(extensionTask!.id, {
        requestedDays: Number(extensionDays),
        reason: extensionReason,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'extensions'] })
      setExtensionTask(null)
      setExtensionReason('')
      setExtensionDays('1')
      toast({
        title: 'Extension requested',
        description: 'An administrator will review the request.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Extension could not be requested',
        description: responseMessage(error, 'Only an overdue assignment can be extended.'),
        tone: 'error',
      })
    },
  })

  const records = useMemo(() => tasks.data?.content ?? [], [tasks.data])
  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase()
    return records.filter((task) => {
      const open = task.status !== 'DONE' && task.status !== 'CANCELLED'
      const matchesStatus =
        statusFilter === 'ALL'
          ? true
          : statusFilter === 'OPEN'
            ? open
            : statusFilter === 'OVERDUE'
              ? task.overdue
              : task.status === statusFilter
      const matchesSearch =
        !needle ||
        `${task.taskTitleSnapshot} ${task.projectName ?? ''}`.toLowerCase().includes(needle)
      return matchesStatus && matchesSearch
    })
  }, [records, search, statusFilter])

  if (tasks.isPending || attendance.isPending) {
    return <PageLoading label="Loading your tasks…" />
  }

  if (tasks.isError) {
    return (
      <div>
        <PageHeader
          description="Your assigned work, status and tracked time."
          eyebrow="My work"
          title="My tasks"
        />
        <ErrorState
          description="Your task assignments could not be loaded. Check your connection and try again."
          onRetry={() => void tasks.refetch()}
          title="Tasks unavailable"
        />
      </div>
    )
  }

  const open = records.filter((task) => task.status !== 'DONE' && task.status !== 'CANCELLED')
  const inProgress = records.filter((task) => task.status === 'IN_PROGRESS')
  const done = records.filter((task) => task.status === 'DONE')
  const overdue = records.filter((task) => task.overdue)
  const canStartTimer = attendance.data?.state === 'WORKING' && !timer.data

  return (
    <div>
      <PageHeader
        actions={
          timer.data ? (
            <Button icon={Square} onClick={() => timerChange.mutate({})} variant="secondary">
              Stop active timer
            </Button>
          ) : undefined
        }
        description="Work assigned to you, with status changes, timers and extension requests recorded against the same attendance session."
        eyebrow="My work"
        meta={
          <>
            <StatusBadge
              status={attendance.data?.state ?? 'NOT_STARTED'}
              label={`Attendance · ${(attendance.data?.state ?? 'NOT_STARTED').replaceAll('_', ' ').toLowerCase()}`}
            />
            {timer.data && <StatusBadge status="IN_PROGRESS" label="Timer running" />}
            {overdue.length > 0 && (
              <Badge tone="danger">
                <AlertTriangle aria-hidden="true" className="size-3.5" />
                {overdue.length} overdue
              </Badge>
            )}
          </>
        }
        title="My tasks"
      />

      {timer.data && (
        <section
          aria-label="Active task timer"
          className="mb-5 flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-brand-200 bg-gradient-to-r from-brand-50 via-white to-white px-5 py-4 shadow-card"
        >
          <div className="flex items-start gap-3">
            <span className="inline-flex size-10 items-center justify-center rounded-xl bg-white text-brand-600 ring-1 ring-inset ring-brand-200">
              <Timer aria-hidden="true" className="size-5" />
            </span>
            <div>
              <p className="text-sm font-semibold text-ink">Task timer active</p>
              <p className="mt-0.5 text-[13px] text-muted">
                Assignment #{timer.data.taskAssignmentId} ·{' '}
                <span className="font-semibold text-brand-700 tabular">
                  {formatDuration(liveTimerSeconds)}
                </span>{' '}
                tracked · started {formatTimestamp(timer.data.startedAtUtc, timezone)}
              </p>
            </div>
          </div>
          <Button
            isLoading={timerChange.isPending}
            onClick={() => timerChange.mutate({})}
            variant="primary"
          >
            Stop timer
          </Button>
        </section>
      )}

      <section aria-label="Task summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail="Assigned and not closed"
          icon={ListChecks}
          label="Open tasks"
          tone="brand"
          value={String(open.length)}
        />
        <DashboardStatCard
          detail="Actively being worked"
          icon={CircleDot}
          label="In progress"
          tone="info"
          value={String(inProgress.length)}
        />
        <DashboardStatCard
          detail="Completed assignments"
          icon={CheckCircle2}
          label="Done"
          tone="success"
          value={String(done.length)}
        />
        <DashboardStatCard
          detail={overdue.length > 0 ? 'Past the effective due date' : 'Nothing past due'}
          icon={AlertTriangle}
          label="Overdue"
          tone={overdue.length > 0 ? 'danger' : 'neutral'}
          value={String(overdue.length)}
        />
      </section>

      <Card className="mt-5">
        <CardHeader
          description="Search your assignments and narrow the list by status."
          icon={CheckSquare}
          title="Assignments"
        />
        <CardBody className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_13rem]">
            <SearchInput
              label="Search my tasks"
              onValueChange={setSearch}
              placeholder="Search task or project"
              value={search}
            />
            <FilterDropdown
              label="Status"
              onChange={setStatusFilter}
              options={statusOptions}
              value={statusFilter}
            />
          </div>

          <DataTable
            caption="Your task assignments"
            columns={[
              {
                id: 'task',
                header: 'Task',
                cell: (task: TaskAssignment) => (
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="text-[13px] font-semibold text-ink">{task.taskTitleSnapshot}</p>
                      {task.overdue && <Badge tone="danger">Overdue</Badge>}
                    </div>
                    <p className="mt-0.5 text-[11px] text-slate-500">
                      {task.projectName ?? 'No project'} · scheduled {formatShortDate(task.scheduledFor)}
                      {task.effectiveDueOn ? ` · due ${formatShortDate(task.effectiveDueOn)}` : ''}
                    </p>
                    {task.description && (
                      <p className="mt-1 line-clamp-2 max-w-md text-[11px] leading-4 text-slate-500">
                        {task.description}
                      </p>
                    )}
                  </div>
                ),
              },
              {
                id: 'priority',
                header: 'Priority',
                cell: (task: TaskAssignment) => <StatusBadge status={task.priority} />,
              },
              {
                id: 'status',
                header: 'Status',
                cell: (task: TaskAssignment) => (
                  <div className="flex items-center gap-2">
                    <label className="sr-only" htmlFor={`task-status-${task.id}`}>
                      Status for {task.taskTitleSnapshot}
                    </label>
                    <select
                      className="min-h-9 rounded-lg border border-slate-200 bg-white px-2.5 text-[12px] font-medium text-slate-700 shadow-sm transition focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10 disabled:cursor-not-allowed disabled:opacity-60"
                      disabled={statusChange.isPending}
                      id={`task-status-${task.id}`}
                      onChange={(event) =>
                        statusChange.mutate({
                          id: task.id,
                          status: event.target.value as TaskAssignmentStatus,
                        })
                      }
                      value={task.status}
                    >
                      {statuses.map((status) => (
                        <option key={status} value={status}>
                          {statusLabels[status]}
                        </option>
                      ))}
                    </select>
                  </div>
                ),
              },
              {
                id: 'time',
                header: 'Tracked',
                cell: (task: TaskAssignment) => (
                  <div className="text-[12px] text-slate-600">
                    <p className="font-semibold tabular">{formatDuration(task.totalWorkedSeconds)}</p>
                    <button
                      className="mt-0.5 inline-flex items-center gap-1 text-[11px] font-semibold text-brand-600 hover:text-brand-700"
                      onClick={() => setTimersTask(task)}
                      type="button"
                    >
                      <History aria-hidden="true" className="size-3" />
                      Timers
                    </button>
                  </div>
                ),
              },
              {
                id: 'timer',
                header: 'Timer',
                cell: (task: TaskAssignment) =>
                  timer.data?.taskAssignmentId === task.id ? (
                    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-[12px] font-semibold text-brand-700">
                      <span aria-hidden="true" className="size-1.5 animate-pulse rounded-full bg-brand-500" />
                      Running
                    </span>
                  ) : (
                    <Button
                      disabled={!canStartTimer || timerChange.isPending}
                      icon={Play}
                      onClick={() => timerChange.mutate({ assignmentId: task.id })}
                      size="sm"
                      variant="secondary"
                    >
                      Start
                    </Button>
                  ),
              },
              {
                id: 'actions',
                header: <span className="sr-only">Actions</span>,
                className: 'text-right',
                headerClassName: 'text-right',
                cell: (task: TaskAssignment) => (
                  <div className="flex justify-end gap-1">
                    {task.status !== 'DONE' && task.status !== 'CANCELLED' && (
                      <Button
                        icon={CheckCircle2}
                        onClick={() => statusChange.mutate({ id: task.id, status: 'DONE' })}
                        size="sm"
                        variant="ghost"
                      >
                        Completed
                      </Button>
                    )}
                    {task.overdue && (
                      <Button
                        icon={AlertTriangle}
                        onClick={() => setExtensionTask(task)}
                        size="sm"
                        variant="ghost"
                      >
                        Request extension
                      </Button>
                    )}
                  </div>
                ),
              },
            ]}
            data={filtered}
            emptyDescription={
              records.length === 0
                ? 'An administrator can assign work to you. Assignments will appear here.'
                : 'No task matches the current search and status filter.'
            }
            emptyIcon={CheckSquare}
            emptyTitle={records.length === 0 ? 'No task assignments' : 'No matching tasks'}
            getRowKey={(task) => task.id}
            minWidthClassName="min-w-[1080px]"
          />
          <p className="text-xs leading-5 text-slate-500">
            Start a task timer only while you are signed in and working. One timer can run at a
            time; breaks and sign-out stop it automatically.
          </p>
        </CardBody>
      </Card>

      <Card className="mt-5">
        <CardHeader
          description="Requested due-date extensions and their outcome."
          icon={Clock3}
          title="My extension requests"
        />
        <CardBody>
          {extensions.isPending ? (
            <p className="py-4 text-center text-sm text-muted" role="status">
              Loading extension requests…
            </p>
          ) : extensions.isError ? (
            <ErrorState
              description="Extension requests could not be loaded."
              onRetry={() => void extensions.refetch()}
              title="Extensions unavailable"
            />
          ) : (extensions.data?.content.length ?? 0) === 0 ? (
            <p className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-sm text-muted">
              No extension requests yet. Overdue tasks can request one.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
              {extensions.data?.content.map((extension) => (
                <li className="flex flex-wrap items-center justify-between gap-3 px-4 py-3" key={extension.id}>
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="text-[13px] font-semibold text-ink">
                        Assignment #{extension.taskAssignmentId}
                      </p>
                      <StatusBadge status={extension.status} />
                      <span className="text-[11px] text-slate-500">
                        {extension.requestedDays} day{extension.requestedDays === 1 ? '' : 's'} requested
                        {extension.approvedDays != null ? ` · ${extension.approvedDays} approved` : ''}
                      </span>
                    </div>
                    <p className="mt-1 text-[12px] text-slate-600">{extension.reason}</p>
                    {extension.reviewerReason && (
                      <p className="mt-1 text-[11px] text-slate-500">
                        Reviewer: {extension.reviewerReason}
                      </p>
                    )}
                  </div>
                  {extension.effectiveDueOn && (
                    <span className="text-[11px] font-medium text-slate-500">
                      Due {formatShortDate(extension.effectiveDueOn)}
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
        </CardBody>
      </Card>

      <Modal
        footer={
          <>
            <Button onClick={() => setExtensionTask(null)} variant="secondary">
              Close
            </Button>
            <Button
              disabled={!extensionReason.trim() || Number(extensionDays) < 1}
              isLoading={extensionRequest.isPending}
              onClick={() => extensionRequest.mutate()}
              variant="primary"
            >
              Send request
            </Button>
          </>
        }
        onClose={() => setExtensionTask(null)}
        open={extensionTask !== null}
        size="sm"
        title="Request a due-date extension"
      >
        <div className="space-y-4">
          <p className="text-[13px] leading-5 text-slate-600">
            {extensionTask?.taskTitleSnapshot} · currently due{' '}
            {extensionTask?.effectiveDueOn ? formatShortDate(extensionTask.effectiveDueOn) : 'not set'}.
          </p>
          <TextInput
            id="extension-days"
            label="Extra days"
            min={1}
            onChange={(event) => setExtensionDays(event.target.value)}
            type="number"
            value={extensionDays}
          />
          <TextareaField
            id="extension-reason"
            label="Reason"
            onChange={(event) => setExtensionReason(event.target.value)}
            required
            value={extensionReason}
          />
        </div>
      </Modal>

      <Modal
        onClose={() => setTimersTask(null)}
        open={timersTask !== null}
        size="md"
        title="Task timer history"
      >
        {timers.isPending ? (
          <p className="py-4 text-center text-sm text-muted" role="status">
            Loading timers…
          </p>
        ) : timers.isError ? (
          <ErrorState
            description="Timers could not be loaded."
            onRetry={() => void timers.refetch()}
            title="Timers unavailable"
          />
        ) : (timers.data?.content.length ?? 0) === 0 ? (
          <p className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-sm text-muted">
            No timers recorded for this task.
          </p>
        ) : (
          <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
            {timers.data?.content.map((item) => (
              <li className="flex flex-wrap items-center justify-between gap-3 px-4 py-3" key={item.id}>
                <div>
                  <p className="text-[13px] font-semibold text-ink tabular">
                    {formatDuration(item.durationSeconds)}
                  </p>
                  <p className="text-[11px] text-slate-500">
                    {formatTimestamp(item.startedAtUtc, timezone)} –{' '}
                    {item.endedAtUtc ? formatTimestamp(item.endedAtUtc, timezone) : 'running'}
                  </p>
                </div>
                <span className="text-[11px] font-medium text-slate-500">
                  {item.endReasonLabel ?? (item.endReason ? item.endReason.replaceAll('_', ' ').toLowerCase() : '')}
                </span>
              </li>
            ))}
          </ul>
        )}
      </Modal>
    </div>
  )
}

