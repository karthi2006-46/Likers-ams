import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  AlertTriangle,
  ArrowUpRight,
  CalendarDays,
  CalendarOff,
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
  type AttendanceDayType,
  type AttendanceRecord,
  type AttendanceState,
  type AttendanceTone,
} from '../../api/attendance'
import { listMyTaskAssignments } from '../../api/tasks'
import { useSession } from '../../app/session'
import { Badge, StatusBadge, type BadgeTone } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import {
  formatDuration,
  formatDurationPrecise,
  formatScheduleTime,
  formatShortDate,
  formatTimestamp,
  formatWorkday,
  humanize,
} from '../../lib/format'
import { useLiveSeconds } from '../../lib/serverTime'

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

const dayTypeCopy: Record<
  AttendanceDayType,
  { title: string; description: string; tone: BadgeTone }
> = {
  WORKING_DAY: {
    title: 'Working day',
    description: 'Shift rules apply for today.',
    tone: 'brand',
  },
  LEAVE: {
    title: 'Today is leave',
    description: 'Approved leave is scheduled for today. No attendance is expected.',
    tone: 'info',
  },
  HOLIDAY: {
    title: 'Today is a holiday',
    description: 'Today is a company holiday. Attendance is optional.',
    tone: 'success',
  },
  WEEKLY_OFF: {
    title: 'Today is a weekly off',
    description: 'Today is a weekly off. Attendance is optional.',
    tone: 'neutral',
  },
}

const toneText: Record<AttendanceTone, string> = {
  RED: 'text-red-700',
  GREEN: 'text-emerald-700',
  YELLOW: 'text-amber-700',
  NEUTRAL: 'text-slate-700',
}

function Metric({
  label,
  tone,
  value,
  detail,
}: {
  label: string
  tone: AttendanceTone
  value: string
  detail?: string
}) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-3">
      <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">{label}</p>
      <p className={`mt-1 text-lg font-semibold tracking-tight tabular ${toneText[tone]}`}>
        {value}
      </p>
      {detail && <p className="mt-0.5 text-[11px] text-slate-500">{detail}</p>}
    </div>
  )
}

export function EmployeeDashboard() {
  const { user } = useSession()
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [actionError, setActionError] = useState<string | null>(null)

  const attendance = useQuery({
    queryKey: ['attendance', 'today'],
    queryFn: getTodayAttendance,
    refetchInterval: 30_000,
  })
  const tasks = useQuery({
    queryKey: ['tasks', 'mine'],
    queryFn: listMyTaskAssignments,
  })
  const history = useQuery({
    queryKey: ['attendance', 'history'],
    queryFn: () => getAttendanceHistory(),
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
        setActionError('An attendance action conflicts with today’s session. Refreshing…')
        void queryClient.invalidateQueries({ queryKey: ['attendance', 'today'] })
      } else {
        setActionError('Attendance could not be updated. Refresh and try again.')
      }
    },
  })

  const current = attendance.data
  const isOpen = current?.state === 'WORKING' || current?.state === 'ON_BREAK'
  const activeBreak = current?.breaks.find((item) => item.endedAtUtc === null)
  const liveLogin = useLiveSeconds(
    current?.metrics?.loginSeconds ?? current?.workedSeconds ?? 0,
    isOpen,
  )
  const liveNet = useLiveSeconds(
    current?.metrics?.netWorkSeconds ?? current?.workedSeconds ?? 0,
    current?.state === 'WORKING',
  )
  const liveBreak = useLiveSeconds(
    current?.metrics?.breakSeconds ?? current?.breakSeconds ?? 0,
    current?.state === 'ON_BREAK',
  )
  const liveActiveBreak = useLiveSeconds(activeBreak?.durationSeconds ?? 0, activeBreak != null)

  if (attendance.isPending) return <PageLoading label="Loading your attendance…" />
  if (attendance.isError || !current) {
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

  const dayType = current.dayType ?? 'WORKING_DAY'
  const dayCopy = dayTypeCopy[dayType]
  const metrics = current.metrics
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
            <Badge dot tone={dayCopy.tone}>
              {dayCopy.title}
            </Badge>
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarDays aria-hidden="true" className="size-3.5 text-slate-400" />
              {formatWorkday(current.workday)}
            </span>
          </>
        }
        title="Employee dashboard"
      />

      <div className="mb-5 flex flex-wrap items-start gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3.5 shadow-card">
        <span className="inline-flex size-9 shrink-0 items-center justify-center rounded-xl bg-slate-100 text-slate-600">
          {dayType === 'LEAVE' ? (
            <CalendarOff aria-hidden="true" className="size-4" />
          ) : (
            <CalendarDays aria-hidden="true" className="size-4" />
          )}
        </span>
        <div className="min-w-0">
          <p className="text-sm font-semibold text-ink">{dayCopy.title}</p>
          <p className="mt-0.5 text-[13px] text-muted">{dayCopy.description}</p>
        </div>
        {metrics?.late && (
          <Badge className="ml-auto" tone="danger">
            <AlertTriangle aria-hidden="true" className="size-3.5" />
            {metrics.lateLabel}
          </Badge>
        )}
      </div>

      {current.dayResultStatus === 'ABSENT' && (
        <div className="mb-5 rounded-2xl border border-red-200 bg-red-50 px-4 py-3.5 text-sm text-red-800">
          <span className="font-semibold">Absent today.</span> No attendance was recorded for this
          working day. If this is wrong, request a correction from My attendance.
        </div>
      )}
      {current.incomplete && (
        <div className="mb-5 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3.5 text-sm text-amber-900">
          <span className="font-semibold">Incomplete day.</span> A sign-out is missing. Request a
          correction from My attendance or ask an administrator to review it.
        </div>
      )}
      {current.needsReview && !current.incomplete && (
        <div className="mb-5 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3.5 text-sm text-amber-900">
          <span className="font-semibold">Needs review.</span> An administrator will check this
          attendance record.
        </div>
      )}

      <section aria-label="Today's summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail={stateLabels[current.state]}
          icon={Clock3}
          label="Attendance status"
          tone={current.state === 'WORKING' ? 'success' : current.state === 'ON_BREAK' ? 'warning' : 'brand'}
          value={stateLabels[current.state]}
        />
        <DashboardStatCard
          detail="Live, breaks excluded"
          icon={Timer}
          label="Net work"
          tone={metrics?.netWorkTone === 'RED' ? 'danger' : 'success'}
          value={formatDurationPrecise(liveNet)}
        />
        <DashboardStatCard
          detail={`${current.breaks.length} break${current.breaks.length === 1 ? '' : 's'} recorded`}
          icon={Coffee}
          label="Break time"
          tone={metrics?.breakTone === 'RED' ? 'danger' : 'warning'}
          value={formatDurationPrecise(liveBreak)}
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
            description="Live values are anchored to server time and refresh from the server every 30 seconds."
            icon={Clock3}
            title="Today's attendance"
          />
          <CardBody>
            <div className="grid gap-3 sm:grid-cols-3">
              <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Sign in
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-ink tabular">
                  {current.clockInAtUtc
                    ? formatTimestamp(current.clockInAtUtc, current.timezoneId)
                    : 'Not yet'}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Sign out
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-ink tabular">
                  {current.clockOutAtUtc
                    ? formatTimestamp(current.clockOutAtUtc, current.timezoneId)
                    : '—'}
                </p>
              </div>
              <div className="rounded-xl border border-brand-100 bg-brand-50/70 p-3.5">
                <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-brand-700">
                  Login hours
                </p>
                <p className="mt-1.5 text-lg font-semibold tracking-tight text-brand-800 tabular">
                  {formatDurationPrecise(liveLogin)}
                </p>
              </div>
            </div>

            {metrics && (
              <div className="mt-4">
                <p className="mb-2 text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                  Policy metrics
                </p>
                <div className="grid gap-2.5 sm:grid-cols-2 xl:grid-cols-3">
                  <Metric
                    detail={`Allowance ${formatDuration(metrics.breakAllowanceSeconds)}`}
                    label="Break"
                    tone={metrics.breakTone}
                    value={formatDurationPrecise(liveBreak)}
                  />
                  <Metric
                    detail={`Required ${formatDuration(metrics.requiredNetSeconds)}`}
                    label="Net work"
                    tone={metrics.netWorkTone}
                    value={formatDurationPrecise(liveNet)}
                  />
                  <Metric
                    label="Overtime"
                    tone={metrics.overtimeTone}
                    value={formatDuration(metrics.overtimeSeconds)}
                  />
                  <Metric
                    label="Shortfall"
                    tone={metrics.shortfallTone}
                    value={formatDuration(metrics.shortfallSeconds)}
                  />
                  <Metric
                    label="Late"
                    tone={metrics.lateTone}
                    value={metrics.late ? `${metrics.lateMinutes}m` : 'On time'}
                  />
                  <div className="rounded-xl border border-dashed border-slate-200 p-3">
                    <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                      Shift
                    </p>
                    {current.shiftStartTime && current.shiftEndTime ? (
                      <>
                        <p className="mt-1 text-[13px] font-semibold text-ink tabular">
                          {formatScheduleTime(current.shiftStartTime)} –{' '}
                          {formatScheduleTime(current.shiftEndTime)}
                        </p>
                        <p className="text-[11px] text-slate-500">
                          {formatDuration(current.shiftSeconds ?? 0)} shift
                        </p>
                      </>
                    ) : (
                      <p className="mt-1 text-[13px] leading-5 text-slate-500">
                        {current.scheduleType
                          ? `${humanize(current.scheduleType)} · flexible hours`
                          : 'No active schedule is assigned.'}
                      </p>
                    )}
                  </div>
                </div>
              </div>
            )}

            {current.state === 'NOT_STARTED' && (
              <p className="mt-4 text-sm text-muted">
                <span className="font-medium text-slate-700">Attendance has not started.</span>{' '}
                {dayType === 'WORKING_DAY'
                  ? 'Sign in when you are ready to begin. An ended working day without a sign-in is recorded absent by the end-of-day job.'
                  : 'No sign-in is required today, but you may still sign in if you work.'}
              </p>
            )}
            {current.state === 'WORKING' && (
              <p className="mt-4 text-sm text-muted">
                You are signed in. Start a break whenever you need to step away.
              </p>
            )}
            {current.state === 'ON_BREAK' && (
              <p className="mt-4 text-sm text-muted">
                You are on a break{activeBreak ? ` (${formatDurationPrecise(liveActiveBreak)})` : ''}.
                End the break to resume your net work time.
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
                  Sign in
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
                    Sign out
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
                        {formatDuration(
                          item.endedAtUtc ? item.durationSeconds : liveActiveBreak,
                        )}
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
                      {task.overdue && <span className="font-semibold text-red-600">Overdue</span>}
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
                  to="/attendance"
                >
                  My attendance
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
                recent.map((record: AttendanceRecord) => {
                  const incomplete = record.incomplete ?? false
                  const statusLabel = incomplete
                    ? 'Incomplete · missing sign-out'
                    : record.dayResultStatus
                      ? humanize(record.dayResultStatus)
                      : stateLabels[record.state].toLowerCase()
                  return (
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
                            {statusLabel}
                          </p>
                        </div>
                      </div>
                      <span className="text-xs font-semibold text-slate-600 tabular">
                        {formatDuration(record.workedSeconds)}
                      </span>
                    </div>
                  )
                })
              )}
            </CardBody>
          </Card>
        </div>
      </div>
    </div>
  )
}
