import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CheckCircle2,
  CheckSquare,
  CircleDot,
  Clock3,
  ListChecks,
  Play,
  Square,
  Timer,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { getTodayAttendance } from '../../api/attendance'
import {
  getActiveTaskTimer,
  listMyTaskAssignments,
  startTaskTimer,
  stopTaskTimer,
  updateMyTaskStatus,
  type TaskAssignment,
  type TaskAssignmentStatus,
} from '../../api/tasks'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { formatDuration, formatShortDate } from '../../lib/format'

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
  ...statuses.map((status) => ({ label: statusLabels[status], value: status })),
]

export default function MyTasks() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState('ALL')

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
    onError: () => {
      toast({
        title: 'Status could not be updated',
        description: 'Refresh the task list and try again.',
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
      ])
      toast({
        title: result.endedAtUtc ? 'Timer stopped' : 'Timer started',
        description: result.endedAtUtc
          ? 'Recorded time has been saved against the assignment.'
          : 'Time is now tracked for the selected assignment.',
        tone: 'success',
      })
    },
    onError: () => {
      toast({
        title: 'Timer action failed',
        description: 'You can only track a timer while working, with no other timer active.',
        tone: 'error',
      })
    },
  })

  const records = tasks.data?.content ?? []
  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase()
    return records.filter((task) => {
      const open = task.status !== 'DONE' && task.status !== 'CANCELLED'
      const matchesStatus =
        statusFilter === 'ALL'
          ? true
          : statusFilter === 'OPEN'
            ? open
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
  const canStartTimer = attendance.data?.state === 'WORKING' && !timer.data

  return (
    <div>
      <PageHeader
        actions={
          timer.data ? (
            <Button
              icon={Square}
              onClick={() => timerChange.mutate({})}
              variant="secondary"
            >
              Stop active timer
            </Button>
          ) : undefined
        }
        description="Work assigned to you, with status changes and timers recorded against the same attendance session."
        eyebrow="My work"
        meta={
          <>
            <StatusBadge
              status={attendance.data?.state ?? 'NOT_STARTED'}
              label={`Attendance · ${(attendance.data?.state ?? 'NOT_STARTED').replaceAll('_', ' ').toLowerCase()}`}
            />
            {timer.data && <StatusBadge status="IN_PROGRESS" label="Timer running" />}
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
                  {formatDuration(timer.data.durationSeconds)}
                </span>{' '}
                tracked · started{' '}
                {new Intl.DateTimeFormat(undefined, {
                  hour: 'numeric',
                  minute: '2-digit',
                }).format(new Date(`${timer.data.startedAtUtc}Z`))}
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
          detail={
            attendance.data?.state === 'WORKING'
              ? 'Attendance is running — timers available'
              : 'Clock in to enable task timers'
          }
          icon={Clock3}
          label="Timer availability"
          tone={attendance.data?.state === 'WORKING' ? 'success' : 'neutral'}
          value={attendance.data?.state === 'WORKING' ? 'Ready' : 'Paused'}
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
                    <p className="text-[13px] font-semibold text-ink">{task.taskTitleSnapshot}</p>
                    <p className="mt-0.5 text-[11px] text-slate-500">
                      {task.projectName ?? 'No project'} · scheduled{' '}
                      {formatShortDate(task.scheduledFor)}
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
                      Start timer
                    </Button>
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
            minWidthClassName="min-w-[900px]"
          />
          <p className="text-xs leading-5 text-slate-500">
            Start a task timer only while you are clocked in and working. One timer can run at a
            time; breaks and clock-out stop it automatically.
          </p>
        </CardBody>
      </Card>
    </div>
  )
}
