import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Activity,
  CalendarDays,
  Bell,
  CheckSquare,
  Clock3,
  FileBarChart,
  LayoutDashboard,
  LogOut,
  Pause,
  Play,
  Users,
  ShieldCheck,
} from 'lucide-react'
import { lazy, Suspense, useState, type FormEvent } from 'react'
import {
  clockIn,
  clockOut,
  endBreak,
  getAttendanceHistory,
  getAttendanceReviewSummary,
  getTeamAttendance,
  getTodayAttendance,
  startBreak,
  type AttendanceRecord,
  type AttendanceState,
  type TeamAttendanceItem,
} from '../../api/attendance'
import { type AuthenticatedUser } from '../../api/auth'
import {
  getActiveTaskTimer,
  listMyTaskAssignments,
  startTaskTimer,
  stopTaskTimer,
  updateMyTaskStatus,
  type TaskAssignmentStatus,
} from '../../api/tasks'
import { flagAttendanceForReview } from '../../api/attendanceReviews'

const LeaveManagement = lazy(() => import('../leave/LeaveManagement'))
const Notifications = lazy(() => import('../notifications/Notifications'))
const AttendanceReviews = lazy(() => import('../attendance/AttendanceReviews'))
const AttendanceReports = lazy(() => import('../reports/AttendanceReports'))
const AuditLog = lazy(() => import('../audit/AuditLog'))
const TaskManagement = lazy(() => import('../tasks/TaskManagement'))

type WorkspacePage = 'dashboard' | 'tasks' | 'task-management' | 'hours' | 'attendance' | 'team' | 'leave' | 'notifications' | 'reviews' | 'reports' | 'audit'

const stateLabels: Record<AttendanceState, string> = {
  NOT_STARTED: 'Not started',
  WORKING: 'Working',
  ON_BREAK: 'On break',
  COMPLETED: 'Completed',
}

const taskStatuses: TaskAssignmentStatus[] = [
  'TODO',
  'IN_PROGRESS',
  'ON_HOLD',
  'DONE',
  'CANCELLED',
  'BLOCKED',
]

export default function Workspace({
  user,
  onSignOut,
  onOpenEmployees,
  onOpenSchedules,
}: {
  user: AuthenticatedUser
  onSignOut: () => void
  onOpenEmployees: () => void
  onOpenSchedules: () => void
}) {
  const [page, setPage] = useState<WorkspacePage>('dashboard')
  const employeeNavigation = [
    { id: 'dashboard' as const, label: 'Dashboard', icon: LayoutDashboard },
    { id: 'tasks' as const, label: 'My tasks', icon: CheckSquare },
    { id: 'hours' as const, label: 'My hours', icon: Clock3 },
    { id: 'attendance' as const, label: 'My attendance', icon: CalendarDays },
    { id: 'reports' as const, label: 'My reports', icon: FileBarChart },
    { id: 'leave' as const, label: 'My leave', icon: CalendarDays },
    { id: 'notifications' as const, label: 'Notifications', icon: Bell },
    { id: 'reviews' as const, label: 'My reviews', icon: ShieldCheck },
  ]
  const adminNavigation = [
    { id: 'dashboard' as const, label: 'Dashboard', icon: LayoutDashboard },
    { id: 'team' as const, label: 'Team attendance', icon: Users },
    { id: 'leave' as const, label: 'Leave management', icon: CalendarDays },
    { id: 'notifications' as const, label: 'Notifications', icon: Bell },
    { id: 'reviews' as const, label: 'Review queue', icon: ShieldCheck },
    { id: 'reports' as const, label: 'Reports', icon: FileBarChart },
    { id: 'audit' as const, label: 'Audit log', icon: Activity },
    { id: 'task-management' as const, label: 'Manage tasks', icon: CheckSquare },
  ]
  const navigation = user.role === 'ADMIN' ? adminNavigation : employeeNavigation

  return (
    <div className="grid min-h-[calc(100vh-7rem)] gap-5 md:grid-cols-[230px_minmax(0,1fr)]">
      <aside className="flex flex-col rounded-2xl border border-border bg-white p-4 shadow-card transition-all duration-300 hover:shadow-lg">
        <div className="mb-5 flex items-center gap-3 px-2 transition-transform duration-300 hover:scale-[1.02]">
          <div aria-hidden="true" className="flex size-10 items-center justify-center rounded-xl bg-primary font-bold text-white transition-transform duration-300 hover:rotate-3 hover:scale-105">L</div>
          <div>
            <p className="text-sm font-bold">Likers AMS</p>
            <p className="text-xs text-muted">{user.role === 'ADMIN' ? 'Admin workspace' : 'Employee workspace'}</p>
          </div>
        </div>
        <nav aria-label="Primary navigation" className="flex gap-2 overflow-x-auto md:flex-col">
          {navigation.map(({ id, label, icon: Icon }) => (
            <button
              aria-current={page === id ? 'page' : undefined}
              className={`inline-flex min-h-10 shrink-0 items-center gap-3 rounded-lg px-3 text-left text-sm font-medium transition-all duration-200 ease-in-out ${
                page === id ? 'bg-indigo-50 text-primary shadow-sm' : 'text-slate-600 hover:bg-slate-50 hover:translate-x-1'
              }`}
              key={id}
              onClick={() => setPage(id)}
              type="button"
            >
              <Icon aria-hidden="true" size={17} />
              {label}
            </button>
          ))}
          {user.role === 'ADMIN' && (
            <>
              <button
                className="inline-flex min-h-10 shrink-0 items-center gap-3 rounded-lg px-3 text-left text-sm font-medium text-slate-600 transition hover:bg-slate-50"
                onClick={onOpenEmployees}
                type="button"
              >
                <Users aria-hidden="true" size={17} />
                Manage employees
              </button>
              <button
                className="inline-flex min-h-10 shrink-0 items-center gap-3 rounded-lg px-3 text-left text-sm font-medium text-slate-600 transition hover:bg-slate-50"
                onClick={onOpenSchedules}
                type="button"
              >
                <CalendarDays aria-hidden="true" size={17} />
                Manage schedules and holidays
              </button>
            </>
          )}
        </nav>
        <div className="mt-auto border-t border-border pt-4">
          <p className="truncate px-3 text-sm font-medium" title={user.loginId}>{user.loginId}</p>
          <button
            className="mt-2 inline-flex min-h-10 w-full items-center gap-3 rounded-lg px-3 text-left text-sm font-medium text-slate-600 hover:bg-slate-50"
            onClick={onSignOut}
            type="button"
          >
            <LogOut aria-hidden="true" size={17} />
            Sign out
          </button>
        </div>
      </aside>

      <main className="min-w-0 rounded-2xl border border-border bg-white p-5 shadow-card sm:p-7">
        <Suspense fallback={<LoadingState label="Loading workspace view…" />}>
          {page === 'notifications'
            ? <Notifications />
            : page === 'leave'
                ? <LeaveManagement role={user.role} />
                : page === 'reviews'
                  ? <AttendanceReviews role={user.role} />
                  : page === 'reports'
                    ? <AttendanceReports role={user.role} />
                    : page === 'audit'
                      ? <AuditLog />
                      : page === 'task-management'
                        ? <TaskManagement />
                        : user.role === 'ADMIN'
                          ? <AdminDashboard teamView={page === 'team'} />
                          : page === 'tasks'
                            ? <MyTasks />
                            : page === 'hours'
                              ? <MyHours />
                              : page === 'attendance'
                                ? <MyAttendance />
                                : <EmployeeDashboard />}
        </Suspense>
      </main>
    </div>
  )
}

function EmployeeDashboard() {
  const queryClient = useQueryClient()
  const attendance = useQuery({ queryKey: ['attendance', 'today'], queryFn: getTodayAttendance })
  const tasks = useQuery({ queryKey: ['tasks', 'mine'], queryFn: listMyTaskAssignments })
  const [actionError, setActionError] = useState<string | null>(null)
  const action = useMutation({
    mutationFn: async (name: 'clock-in' | 'clock-out' | 'start-break' | 'end-break') => {
      if (name === 'clock-in') return clockIn()
      if (name === 'clock-out') return clockOut()
      if (name === 'start-break') return startBreak()
      const activeBreak = attendance.data?.breaks.find((item) => item.endedAtUtc === null)
      if (!activeBreak) throw new Error('No active break is available to end.')
      return endBreak(activeBreak.id)
    },
    onSuccess: async (record) => {
      setActionError(null)
      queryClient.setQueryData(['attendance', 'today'], record)
      await queryClient.invalidateQueries({ queryKey: ['attendance', 'history'] })
    },
      onError: (error: unknown) => {
        const axiosError = error as { response?: { status?: number } }
        if (axiosError.response?.status === 409) {
          setActionError('An attendance session already exists for today. Refreshing…')
          queryClient.invalidateQueries({ queryKey: ['attendance', 'today'] })
        } else {
          setActionError('Attendance could not be updated. Refresh and try again.')
        }
      },
  })

  if (attendance.isPending) return <LoadingState label="Loading your attendance…" />
  if (attendance.isError || !attendance.data) {
    return <ErrorState message="Your attendance could not be loaded." onRetry={() => void attendance.refetch()} />
  }

  const current = attendance.data
  const taskCount = tasks.data?.content.filter((task) => task.status !== 'DONE' && task.status !== 'CANCELLED').length
  return (
    <div>
      <PageHeading eyebrow="Your workday" title="Employee dashboard" description={`Attendance for ${current.workday}`} />
      <section aria-labelledby="attendance-card-title" className="mt-6 rounded-xl border border-border bg-slate-50 p-5">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-wide text-muted">Attendance</p>
            <h2 className="mt-1 text-xl font-semibold" id="attendance-card-title">{stateLabels[current.state]}</h2>
            {current.state === 'NOT_STARTED' && (
              <p className="mt-1 text-sm text-muted">Attendance has not started.</p>
            )}
            {current.clockInAtUtc && (
              <p className="mt-2 text-sm text-muted">
                Clocked in {formatTimestamp(current.clockInAtUtc, current.timezoneId)}
              </p>
            )}
          </div>
          <div className="rounded-lg bg-white px-4 py-3 text-right">
            <p className="text-xs text-muted">Net work time</p>
            <p className="mt-1 text-lg font-semibold">{formatDuration(current.workedSeconds)}</p>
            <p className="text-xs text-muted">Breaks {formatDuration(current.breakSeconds)}</p>
          </div>
        </div>
        {actionError && <p className="mt-4 animate-fade-in text-sm text-rose-700" role="alert">{actionError}</p>}
        <div className="mt-5 flex flex-wrap gap-2">
          {current.state === 'NOT_STARTED' && (
            <button className="button-primary transition-transform duration-200 active:scale-95" disabled={action.isPending} onClick={() => action.mutate('clock-in')} type="button">
              <Play aria-hidden="true" size={16} /> Clock in
            </button>
          )}
          {current.state === 'WORKING' && (
            <>
              <button className="button-primary transition-transform duration-200 active:scale-95" disabled={action.isPending} onClick={() => action.mutate('start-break')} type="button">
                <Pause aria-hidden="true" size={16} /> Start break
              </button>
              <button className="button-secondary transition-transform duration-200 active:scale-95" disabled={action.isPending} onClick={() => action.mutate('clock-out')} type="button">Clock out</button>
            </>
          )}
          {current.state === 'ON_BREAK' && (
            <button className="button-primary transition-transform duration-200 active:scale-95" disabled={action.isPending} onClick={() => action.mutate('end-break')} type="button">
              <Play aria-hidden="true" size={16} /> End break
            </button>
          )}
          {current.state === 'COMPLETED' && (
            <p className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-sm font-medium text-emerald-800">
              This workday’s attendance session is complete.
            </p>
          )}
        </div>
      </section>
      <section aria-label="Task summary" className="mt-5 grid gap-4 sm:grid-cols-2">
        <SummaryCard
          label="Open tasks"
          value={tasks.isPending ? '…' : tasks.isError ? 'Unavailable' : String(taskCount ?? 0)}
          detail={tasks.isError ? 'Task list could not be loaded.' : 'Assigned to you'}
        />
        <SummaryCard label="Break time" value={formatDuration(current.breakSeconds)} detail="Excluded from net work time" />
      </section>
      {tasks.isError && <p className="mt-3 text-sm text-rose-700" role="alert">Your task summary could not be loaded.</p>}
    </div>
  )
}

function MyTasks() {
  const queryClient = useQueryClient()
  const attendance = useQuery({ queryKey: ['attendance', 'today'], queryFn: getTodayAttendance })
  const tasks = useQuery({ queryKey: ['tasks', 'mine'], queryFn: listMyTaskAssignments })
  const timer = useQuery({ queryKey: ['task-timer', 'active'], queryFn: getActiveTaskTimer })
  const statusChange = useMutation({
    mutationFn: ({ id, status }: { id: number; status: TaskAssignmentStatus }) => updateMyTaskStatus(id, status),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] }),
  })
  const timerChange = useMutation({
    mutationFn: async ({ assignmentId }: { assignmentId?: number }) => {
      if (assignmentId !== undefined) return startTaskTimer(assignmentId)
      if (!timer.data) throw new Error('There is no active task timer to stop.')
      return stopTaskTimer(timer.data.id)
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['task-timer', 'active'] })
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] })
    },
  })

  return (
    <div>
      <PageHeading eyebrow="Work planning" title="My tasks" description="Your assigned tasks and timer activity." />
      {timer.data && (
        <section aria-label="Active task timer" className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-indigo-100 bg-indigo-50 p-4">
          <div>
            <p className="text-sm font-semibold text-indigo-950">Task timer active</p>
            <p className="mt-1 text-xs text-indigo-800">
              Assignment {timer.data.taskAssignmentId} · {formatDuration(timer.data.durationSeconds)} tracked
            </p>
          </div>
          <button
            className="button-secondary min-h-9"
            disabled={timerChange.isPending}
            onClick={() => timerChange.mutate({})}
            type="button"
          >
            Stop active timer
          </button>
        </section>
      )}
      {tasks.isPending ? <LoadingState label="Loading your tasks…" />
        : tasks.isError ? <ErrorState message="Your tasks could not be loaded." onRetry={() => void tasks.refetch()} />
          : tasks.data.content.length === 0 ? <EmptyState message="No task assignments are available." />
            : (
              <div className="mt-5 overflow-x-auto rounded-lg border border-border">
                <table className="w-full min-w-[700px] text-left text-sm">
                  <thead className="bg-slate-50 text-xs uppercase text-muted">
                    <tr><th className="px-4 py-3">Task</th><th className="px-4 py-3">Scheduled</th><th className="px-4 py-3">Priority</th><th className="px-4 py-3">Status</th><th className="px-4 py-3">Timer</th></tr>
                  </thead>
                  <tbody className="divide-y divide-border">
                    {tasks.data.content.map((task) => (
                      <tr key={task.id}>
                        <td className="px-4 py-3">
                          <p className="font-medium">{task.taskTitleSnapshot}</p>
                          {task.projectName && <p className="mt-1 text-xs text-muted">{task.projectName}</p>}
                        </td>
                        <td className="px-4 py-3 text-muted">{task.scheduledFor}</td>
                        <td className="px-4 py-3">{task.priority}</td>
                        <td className="px-4 py-3">
                          <label className="sr-only" htmlFor={`task-status-${task.id}`}>Status for {task.taskTitleSnapshot}</label>
                          <select
                            className="min-h-9 rounded-md border border-border bg-white px-2"
                            disabled={statusChange.isPending}
                            id={`task-status-${task.id}`}
                            onChange={(event) => statusChange.mutate({ id: task.id, status: event.target.value as TaskAssignmentStatus })}
                            value={task.status}
                          >
                            {taskStatuses.map((status) => <option key={status} value={status}>{status.replace('_', ' ')}</option>)}
                          </select>
                        </td>
                        <td className="px-4 py-3">
                          {timer.data?.taskAssignmentId === task.id ? (
                            <span className="text-xs font-medium text-indigo-700">Timer running</span>
                          ) : (
                            <button
                              className="button-secondary min-h-9"
                              disabled={timerChange.isPending || attendance.data?.state !== 'WORKING' || Boolean(timer.data)}
                              onClick={() => timerChange.mutate({ assignmentId: task.id })}
                              type="button"
                            >
                              Start timer
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
      {attendance.data?.state !== 'WORKING' && (
        <p className="mt-3 text-sm text-muted">Start a task timer only while you are clocked in and working.</p>
      )}
      {(statusChange.isError || timerChange.isError || timer.isError || attendance.isError) && (
        <p className="mt-3 text-sm text-rose-700" role="alert">A task or timer action failed. Refresh the data before trying again.</p>
      )}
      {timer.isPending && <p className="mt-3 text-sm text-muted" role="status">Checking active task timer…</p>}
    </div>
  )
}

function MyHours() {
  const history = useQuery({ queryKey: ['attendance', 'history'], queryFn: () => getAttendanceHistory() })
  const records = history.data?.content ?? []
  const totalWorked = records.reduce((sum, record) => sum + record.workedSeconds, 0)
  const totalBreak = records.reduce((sum, record) => sum + record.breakSeconds, 0)
  return (
    <div>
      <PageHeading eyebrow="Time overview" title="My hours" description="Recent attendance time, with breaks shown separately." />
      {history.isPending ? <LoadingState label="Loading your hours…" />
        : history.isError ? <ErrorState message="Your hours could not be loaded." onRetry={() => void history.refetch()} />
          : (
            <>
              <section className="mt-5 grid gap-4 sm:grid-cols-2">
                <SummaryCard label="Net work time" value={formatDuration(totalWorked)} detail="Across the recent attendance records" />
                <SummaryCard label="Break time" value={formatDuration(totalBreak)} detail="Not included in net work time" />
              </section>
              <AttendanceTable records={records} />
            </>
          )}
    </div>
  )
}

function MyAttendance() {
  const history = useQuery({ queryKey: ['attendance', 'history'], queryFn: () => getAttendanceHistory() })
  return (
    <div>
      <PageHeading eyebrow="Your records" title="My attendance" description="One attendance session per scheduled workday." />
      {history.isPending ? <LoadingState label="Loading your attendance history…" />
        : history.isError ? <ErrorState message="Your attendance history could not be loaded." onRetry={() => void history.refetch()} />
          : <AttendanceTable records={history.data.content} />}
    </div>
  )
}

function AdminDashboard({ teamView }: { teamView: boolean }) {
  const team = useQuery({ queryKey: ['attendance', 'team'], queryFn: () => getTeamAttendance() })
  const review = useQuery({ queryKey: ['attendance', 'review-summary'], queryFn: getAttendanceReviewSummary })
  return (
    <div>
      <PageHeading
        eyebrow="Administration"
        title={teamView ? 'Team attendance' : 'Admin dashboard'}
        description="Current attendance state and records awaiting review."
      />
      {team.isPending || review.isPending ? <LoadingState label="Loading team attendance…" />
        : team.isError || review.isError ? (
          <ErrorState
            message="The team summary could not be loaded. Confirm the company timezone is configured."
            onRetry={() => { void team.refetch(); void review.refetch() }}
          />
        ) : (
          <>
            <section className="mt-5 grid gap-4 sm:grid-cols-2">
              <SummaryCard label="Active employees" value={String(team.data.totalElements)} detail={`Showing ${team.data.content.length} employees on this page`} />
              <SummaryCard label="Needs review" value={String(review.data.needsReviewCount)} detail="Attendance records flagged for Admin review" />
            </section>
            {!teamView && (
              <p className="mt-5 rounded-lg border border-indigo-100 bg-indigo-50 p-4 text-sm text-indigo-900">
                Attendance status is derived from each employee’s single daily session. Use the Review queue to handle flagged records.
              </p>
            )}
            <TeamTable employees={team.data.content} />
          </>
        )}
    </div>
  )
}

function TeamTable({ employees }: { employees: TeamAttendanceItem[] }) {
  if (employees.length === 0) return <EmptyState message="No active employees are available." />
  return (
    <div className="mt-5 overflow-x-auto rounded-lg border border-border">
      <table className="w-full min-w-[640px] text-left text-sm">
        <thead className="bg-slate-50 text-xs uppercase text-muted">
          <tr><th className="px-4 py-3">Employee</th><th className="px-4 py-3">Department</th><th className="px-4 py-3">Workday</th><th className="px-4 py-3">Status</th><th className="px-4 py-3">Net work</th><th className="px-4 py-3">Review</th></tr>
        </thead>
        <tbody className="divide-y divide-border">
          {employees.map(({ employeeId, employeeCode, employeeName, department, attendance }) => (
            <tr key={employeeId}>
              <td className="px-4 py-3"><p className="font-medium">{employeeName}</p><p className="text-xs text-muted">{employeeCode}</p></td>
              <td className="px-4 py-3 text-muted">{department ?? '—'}</td>
              <td className="px-4 py-3">{attendance.workday}</td>
              <td className="px-4 py-3">{stateLabels[attendance.state]}</td>
              <td className="px-4 py-3">{formatDuration(attendance.workedSeconds)}</td>
              <td className="px-4 py-3">
                {attendance.state === 'COMPLETED' && attendance.id !== null
                  ? <FlagReviewButton sessionId={attendance.id} />
                  : <span className="text-muted">—</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function FlagReviewButton({ sessionId }: { sessionId: number }) {
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState(false)
  const flag = useMutation({
    mutationFn: () => flagAttendanceForReview(sessionId, reason),
    onSuccess: async () => {
      setOpen(false)
      setReason('')
      setError(false)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['attendance', 'reviews'] }),
        queryClient.invalidateQueries({ queryKey: ['attendance', 'review-summary'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      ])
    },
    onError: () => setError(true),
  })

  if (!open) {
    return (
      <button className="font-semibold text-primary" onClick={() => setOpen(true)} type="button">
        Flag
      </button>
    )
  }
  return (
    <form className="flex min-w-64 items-center gap-2" onSubmit={(event: FormEvent<HTMLFormElement>) => {
      event.preventDefault()
      flag.mutate()
    }}>
      <label className="sr-only" htmlFor={`review-reason-${sessionId}`}>Review reason</label>
      <input
        className="min-h-9 w-36 rounded border border-border px-2 text-xs"
        id={`review-reason-${sessionId}`}
        maxLength={500}
        onChange={(event) => setReason(event.target.value)}
        placeholder="Review reason"
        required
        value={reason}
      />
      <button className="font-semibold text-primary" disabled={flag.isPending} type="submit">
        {flag.isPending ? 'Saving…' : 'Submit'}
      </button>
      <button className="text-muted" onClick={() => setOpen(false)} type="button">Close</button>
      {error && <span className="sr-only" role="alert">Could not flag this session.</span>}
    </form>
  )
}

function AttendanceTable({ records }: { records: AttendanceRecord[] }) {
  if (records.length === 0) return <EmptyState message="No attendance records are available for this period." />
  return (
    <div className="mt-5 overflow-x-auto rounded-lg border border-border">
      <table className="w-full min-w-[700px] text-left text-sm">
        <thead className="bg-slate-50 text-xs uppercase text-muted">
          <tr><th className="px-4 py-3">Workday</th><th className="px-4 py-3">Clock in</th><th className="px-4 py-3">Clock out</th><th className="px-4 py-3">Net work</th><th className="px-4 py-3">Breaks</th><th className="px-4 py-3">State</th></tr>
        </thead>
        <tbody className="divide-y divide-border">
          {records.map((record) => (
            <tr key={record.id ?? record.workday}>
              <td className="px-4 py-3 font-medium">{record.workday}</td>
              <td className="px-4 py-3">{record.clockInAtUtc ? formatTimestamp(record.clockInAtUtc, record.timezoneId) : '—'}</td>
              <td className="px-4 py-3">{record.clockOutAtUtc ? formatTimestamp(record.clockOutAtUtc, record.timezoneId) : '—'}</td>
              <td className="px-4 py-3">{formatDuration(record.workedSeconds)}</td>
              <td className="px-4 py-3">{formatDuration(record.breakSeconds)}</td>
              <td className="px-4 py-3">{stateLabels[record.state]}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function PageHeading({ eyebrow, title, description }: { eyebrow: string; title: string; description: string }) {
  return (
    <header className="border-b border-border pb-5">
      <p className="text-xs font-semibold uppercase tracking-[0.12em] text-primary">{eyebrow}</p>
      <h1 className="mt-1 text-2xl font-semibold tracking-tight">{title}</h1>
      <p className="mt-2 text-sm text-muted">{description}</p>
    </header>
  )
}

function SummaryCard({ label, value, detail }: { label: string; value: string; detail: string }) {
  return (
    <section className="rounded-xl border border-border p-4">
      <p className="text-sm text-muted">{label}</p>
      <p className="mt-2 text-2xl font-semibold">{value}</p>
      <p className="mt-1 text-xs text-muted">{detail}</p>
    </section>
  )
}

function LoadingState({ label }: { label: string }) {
  return <p className="mt-6 rounded-lg bg-slate-50 p-4 text-sm text-muted" role="status">{label}</p>
}

function EmptyState({ message }: { message: string }) {
  return <p className="mt-5 rounded-lg border border-dashed border-border p-6 text-center text-sm text-muted">{message}</p>
}

function ErrorState({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div className="mt-6 rounded-lg border border-rose-200 bg-rose-50 p-4" role="alert">
      <p className="text-sm text-rose-800">{message}</p>
      <button className="button-secondary mt-3 min-h-9" onClick={onRetry} type="button">Try again</button>
    </div>
  )
}

function formatDuration(seconds: number): string {
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  return `${hours}h ${minutes}m`
}

function formatTimestamp(value: string, timezoneId: string): string {
  const date = new Date(`${value}Z`)
  return new Intl.DateTimeFormat(undefined, {
    hour: 'numeric',
    minute: '2-digit',
    timeZone: timezoneId,
  }).format(date)
}


