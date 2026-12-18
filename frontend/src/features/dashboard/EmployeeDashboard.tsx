import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  ArrowUpRight,
  CalendarDays,
  CheckSquare,
  Clock3,
  Coffee,
  FileBarChart,
  Pause,
  Play,
  Timer,
  TrendingUp,
} from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import {
  clockIn,
  clockOut,
  endBreak,
  getAttendanceHistory,
  getTodayAttendance,
  startBreak,
  type AttendanceState,
} from '../../api/attendance'
import { listMyTaskAssignments } from '../../api/tasks'
import { useSession } from '../../app/session'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { formatDuration, formatShortDate, formatTimestamp, formatWorkday } from '../../lib/format'

const stateLabels: Record<AttendanceState, string> = {
  NOT_STARTED: 'Not started',
  WORKING: 'Working',
  ON_BREAK: 'On break',
  COMPLETED: 'Completed',
}

const taskStatusLabels: Record<string, string> = {
  TODO: 'To do',
  IN_PROGRESS: 'In progress',
  ON_HOLD: 'On hold',
  DONE: 'Done',
  CANCELLED: 'Cancelled',
  BLOCKED: 'Blocked',
}

export function EmployeeDashboard() {
  const { user } = useSession()
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [actionError, setActionError] = useState<string | null>(null)

  const attendance = useQuery({
    queryKey: ['attendance', 'today'],
    queryFn: getTodayAttendance,
  })
  const tasks = useQuery({
    queryKey: ['tasks', 'mine'],
    queryFn: listMyTaskAssignments,
  })
  const history = useQuery({
    queryKey: ['attendance', 'history'],
    queryFn: getAttendanceHistory,
  })

  const action = useMutation({
    mutationFn: async (name: 'clock-in' | 'clock-out' | 'start-break' | 'end-break') => {
      if (name === 'clock-in') return clockIn()
      if (name === 'clock-out') return clockOut()
      if (name === 'start-break') return startBreak()
      const activeBreak = attendance.data?.breaks.find((item) => item.endedAtUtc === null)
      if (!activeBreak) throw new Error('No active break is available to end.')
      return endBreak(activeBreak.id)
    },
    onSuccess: async (record, name) => {
      setActionError(null)
      queryClient.setQueryData(['attendance', 'today'], record)
      await queryClient.invalidateQueries({ queryKey: ['attendance', 'history'] })
      toast({
        title:
          name === 'clock-in'
            ? 'Clocked in'
            : name === 'clock-out'
              ? 'Clocked out'
              : name === 'start-break'
                ? 'Break started'
                : 'Break ended',
        description:
          name === 'clock-in'
            ? 'Your workday has started. Have a focused day.'
            : name === 'clock-out'
              ? 'Your attendance session is now complete.'
              : name === 'start-break'
                ? 'Break time is excluded from net work time.'
                : 'Welcome back. Your timer is running again.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      const axiosError = error as { response?: { status?: number } }
      if (axiosError.response?.status === 409) {
        setActionError('An attendance session already exists for today. Refreshing…')
        void queryClient.invalidateQueries({ queryKey: ['attendance', 'today'] })
      } else {
        setActionError('Attendance could not be updated. Refresh and try again.')
      }
    },
  })

  if (attendance.isPending) return <PageLoading label="Loading your attendance…" />
  if (attendance.isError || !attendance.data) {
    return (
      <div>
        <PageHeader
          description="Your live attendance will appear here once the workspace can load it."
          eyebrow="Your workspace"
          title="Employee dashboard"
        />
        <ErrorState
          description="Your attendance could not be loaded. Check your connection and try again."
          onRetry={() => void attendance.refetch()}
          title="Attendance unavailable"
        />
      </div>
    )
  }

  const current = attendance.data
  const openTasks = (tasks.data?.content ?? []).filter(
    (task) => task.status !== 'DONE' && task.status !== 'CANCELLED',
  )
  const focusTasks = [...openTasks]
    .sort((a, b) => b.scheduledFor.localeCompare(a.scheduledFor))
    .slice(0, 4)
  const recent = history.data?.content.slice(0, 4) ?? []

  return (
    <div>
      <PageHeader
        actions={
          <>
            <LinkButton icon={CalendarDays} to="/attendance" variant="secondary">
              My attendance
            </LinkButton>
            <LinkButton icon={CheckSquare} to="/tasks" variant="primary">
              View my tasks
            </LinkButton>
          </>
        }
        description={`Good to see you, ${user.loginId}. Here is how your day is shaping up.`}
        eyebrow="Your workspace"
        meta={
          <>
            <StatusBadge status={current.state} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarDays aria-hidden="true" className="size-3.5 text-slate-400" />
              {formatWorkday(current.workday)}
            </span>
          </>
        }
        title="Employee dashboard"
      />

      <section aria-label="Today's summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail={stateLabels[current.state]}
          icon={Clock3}
          label="Attendance status"
          tone={current.state === 'WORKING' ? 'success' : current.state === 'ON_BREAK' ? 'warning' : 'brand'}
          value={stateLabels[current.state]}
        />
        <DashboardStatCard
          detail="Breaks excluded"
          icon={Timer}
          label="Net work time"
          tone="info"
          value={formatDuration(current.workedSeconds)}
        />
        <DashboardStatCard
          detail={`${current.breaks.length} break${current.breaks.length === 1 ? '' : 's'} recorded`}
          icon={Coffee}
          label="Break time"
          tone="warning"
          value={formatDuration(current.breakSeconds)}
        />
        <DashboardStatCard
          detail="Assigned and still open"
          icon={CheckSquare}
          label="Open tasks"
          tone="success"
          value={tasks.isPending ? '…' : tasks.isError ? '—' : String(openTasks.length)}
        />
      </section>

      <div className="mt-5 grid gap-5 xl:grid-cols-[minmax(0,1.35fr)_minmax(0,1fr)]">
        <Card>
          <CardHeader
            action={<StatusBadge status={current.state} />}
            description="One session per workday. Your clock starts only when you choose."
            icon={Clock3}
            title="Today's attendance"
          />
          <CardBody>
            <div className="grid gap-3 sm:grid-cols-3">
              <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Clock in
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-ink tabular">
                  {current.clockInAtUtc
                    ? formatTimestamp(current.clockInAtUtc, current.timezoneId)
                    : 'Not yet'}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Clock out
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-ink tabular">
                  {current.clockOutAtUtc
                    ? formatTimestamp(current.clockOutAtUtc, current.timezoneId)
                    : '—'}
                </p>
              </div>
              <div className="rounded-xl border border-brand-100 bg-brand-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-brand-700">
                  Net work
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-brand-800 tabular">
                  {formatDuration(current.workedSeconds)}
                </p>
              </div>
            </div>

            {current.state === 'NOT_STARTED' && (
              <p className="mt-4 text-sm text-muted">
                <span className="font-medium text-slate-700">Attendance has not started.</span>{' '}
                Clock in when you are ready to begin.
              </p>
            )}
            {current.state === 'WORKING' && (
              <p className="mt-4 text-sm text-muted">
                You are clocked in. Start a break whenever you need to step away.
              </p>
            )}
            {current.state === 'ON_BREAK' && (
              <p className="mt-4 text-sm text-muted">
                You are on a break. End the break to resume your net work time.
              </p>
            )}
            {current.state === 'COMPLETED' && (
              <p className="mt-4 rounded-lg border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-sm font-medium text-emerald-800">
                This workday’s attendance session is complete.
              </p>
            )}

            {actionError && (
              <p className="mt-4 rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
                {actionError}
              </p>
            )}

            <div className="mt-5 flex flex-wrap items-center gap-2">
              {current.state === 'NOT_STARTED' && (
                <Button
                  isLoading={action.isPending}
                  onClick={() => action.mutate('clock-in')}
                  size="md"
                  variant="primary"
                >
                  <Play aria-hidden="true" className="size-4" />
                  Clock in
                </Button>
              )}
              {current.state === 'WORKING' && (
                <>
                  <Button
                    isLoading={action.isPending}
                    onClick={() => action.mutate('start-break')}
                    variant="primary"
                  >
                    <Pause aria-hidden="true" className="size-4" />
                    Start break
                  </Button>
                  <Button
                    disabled={action.isPending}
                    onClick={() => action.mutate('clock-out')}
                    variant="secondary"
                  >
                    Clock out
                  </Button>
                </>
              )}
              {current.state === 'ON_BREAK' && (
                <Button
                  isLoading={action.isPending}
                  onClick={() => action.mutate('end-break')}
                  variant="primary"
                >
                  <Play aria-hidden="true" className="size-4" />
                  End break
                </Button>
              )}
              {current.state === 'COMPLETED' && (
                <span className="inline-flex items-center gap-1.5 text-sm font-medium text-emerald-700">
                  <TrendingUp aria-hidden="true" className="size-4" />
                  Great work today.
                </span>
              )}
            </div>

            {current.breaks.length > 0 && (
              <div className="mt-5 border-t border-slate-100 pt-4">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Breaks
                </p>
                <ul className="mt-2 space-y-1.5">
                  {current.breaks.map((item) => (
                    <li className="flex items-center justify-between gap-3 text-[13px]" key={item.id}>
                      <span className="inline-flex items-center gap-2 text-slate-600">
                        <Coffee aria-hidden="true" className="size-3.5 text-amber-500" />
                        {formatTimestamp(item.startedAtUtc, current.timezoneId)} –{' '}
                        {item.endedAtUtc
                          ? formatTimestamp(item.endedAtUtc, current.timezoneId)
                          : 'In progress'}
                      </span>
                      <span className="font-medium text-slate-500 tabular">
                        {formatDuration(item.durationSeconds)}
                      </span>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </CardBody>
        </Card>

        <div className="space-y-5">
          <Card>
            <CardHeader
              action={
                <Link
                  className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
                  to="/tasks"
                >
                  All tasks
                  <ArrowUpRight aria-hidden="true" className="size-3.5" />
                </Link>
              }
              description={tasks.isError ? 'Task list could not be loaded.' : 'The work closest to hand.'}
              icon={CheckSquare}
              title="Today's focus"
            />
            <CardBody className="space-y-2">
              {tasks.isPending ? (
                <p className="py-6 text-center text-sm text-muted" role="status">
                  Loading your tasks…
                </p>
              ) : focusTasks.length === 0 ? (
                <div className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center">
                  <p className="text-sm font-medium text-slate-600">No open tasks</p>
                  <p className="mt-1 text-xs text-muted">New assignments will appear here.</p>
                </div>
              ) : (
                focusTasks.map((task) => (
                  <div
                    className="rounded-xl border border-slate-100 px-3.5 py-3 transition hover:border-slate-200 hover:bg-slate-50/60"
                    key={task.id}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <p className="text-[13px] font-semibold leading-5 text-ink">
                        {task.taskTitleSnapshot}
                      </p>
                      <StatusBadge status={task.priority} />
                    </div>
                    <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-slate-500">
                      {task.projectName && <span>{task.projectName}</span>}
                      <span>{formatShortDate(task.scheduledFor)}</span>
                      <span>{taskStatusLabels[task.status] ?? task.status}</span>
                    </div>
                  </div>
                ))
              )}
            </CardBody>
          </Card>

          <Card>
            <CardHeader
              action={
                <Link
                  className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
                  to="/hours"
                >
                  My hours
                  <ArrowUpRight aria-hidden="true" className="size-3.5" />
                </Link>
              }
              description="Your latest recorded sessions."
              icon={FileBarChart}
              title="Recent attendance"
            />
            <CardBody className="space-y-1">
              {history.isPending ? (
                <p className="py-4 text-center text-sm text-muted" role="status">
                  Loading recent records…
                </p>
              ) : recent.length === 0 ? (
                <p className="py-5 text-center text-sm text-muted">No attendance history yet.</p>
              ) : (
                recent.map((record) => (
                  <div
                    className="flex items-center justify-between gap-3 rounded-lg px-1.5 py-2"
                    key={record.id ?? record.workday}
                  >
                    <div className="flex items-center gap-2.5">
                      <span className="inline-flex size-8 items-center justify-center rounded-lg bg-slate-100 text-slate-500">
                        <CalendarDays aria-hidden="true" className="size-4" />
                      </span>
                      <div>
                        <p className="text-[13px] font-medium text-ink">
                          {formatShortDate(record.workday)}
                        </p>
                        <p className="text-[11px] capitalize text-slate-500">
                          {stateLabels[record.state].toLowerCase()}
                        </p>
                      </div>
                    </div>
                    <span className="text-xs font-semibold text-slate-600 tabular">
                      {formatDuration(record.workedSeconds)}
                    </span>
                  </div>
                ))
              )}
            </CardBody>
          </Card>
        </div>
      </div>
    </div>
  )
}
