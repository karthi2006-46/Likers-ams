import { useQuery } from '@tanstack/react-query'
import {
  Activity,
  AlertTriangle,
  ArrowRight,
  CalendarDays,
  CheckSquare,
  ClipboardList,
  Clock3,
  Coffee,
  FileBarChart,
  FileSpreadsheet,
  ShieldCheck,
  UserRound,
  UserRoundCheck,
  Users,
} from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import {
  getAttendanceReviewSummary,
  getTeamAttendance,
  listAdminCorrections,
  type TeamAttendanceItem,
} from '../../api/attendance'
import { listAdminExtensionRequests, listOverdueTaskAssignments } from '../../api/tasks'
import { useSession } from '../../app/session'
import { Avatar } from '../../components/ui/Avatar'
import { StatusBadge } from '../../components/ui/Badge'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pager } from '../../components/ui/Pager'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { formatDuration, formatShortDate } from '../../lib/format'

const quickLinks = [
  {
    to: '/approvals',
    icon: ShieldCheck,
    title: 'Approvals',
    description: 'Corrections and extension requests.',
  },
  {
    to: '/reports/payroll',
    icon: FileSpreadsheet,
    title: 'Payroll & performance',
    description: 'Excel/PDF exports and performance PDF.',
  },
  {
    to: '/employees',
    icon: UserRound,
    title: 'Employee directory',
    description: 'Create, edit and deactivate accounts.',
  },
  {
    to: '/schedules',
    icon: CalendarDays,
    title: 'Schedules & holidays',
    description: 'Shifts, working days and time off.',
  },
  {
    to: '/tasks/manage',
    icon: CheckSquare,
    title: 'Task management',
    description: 'Reusable definitions and assignments.',
  },
  {
    to: '/reports',
    icon: FileBarChart,
    title: 'Attendance reports',
    description: 'Daily, weekly and monthly totals.',
  },
  {
    to: '/work-reports/admin',
    icon: ClipboardList,
    title: 'Work reports',
    description: 'Employee reports and audited edits.',
  },
  {
    to: '/settings',
    icon: Activity,
    title: 'Business settings',
    description: 'Policy values and version history.',
  },
]

export function AdminDashboard() {
  const { user } = useSession()
  const [teamPage, setTeamPage] = useState(0)
  const team = useQuery({
    queryKey: ['attendance', 'team', teamPage],
    queryFn: () => getTeamAttendance(teamPage),
    refetchInterval: 30_000,
  })
  const review = useQuery({
    queryKey: ['attendance', 'review-summary'],
    queryFn: getAttendanceReviewSummary,
  })
  const corrections = useQuery({
    queryKey: ['approvals', 'corrections'],
    queryFn: () => listAdminCorrections(),
  })
  const extensions = useQuery({
    queryKey: ['approvals', 'extensions'],
    queryFn: () => listAdminExtensionRequests(),
  })
  const overdue = useQuery({
    queryKey: ['tasks', 'overdue'],
    queryFn: () => listOverdueTaskAssignments(),
  })

  if (
    team.isPending ||
    review.isPending ||
    corrections.isPending ||
    extensions.isPending ||
    overdue.isPending
  ) {
    return <PageLoading label="Loading team attendance…" />
  }

  if (team.isError || review.isError || corrections.isError || extensions.isError || overdue.isError) {
    return (
      <div>
        <PageHeader
          description="A live read on your team’s attendance and the records waiting for review."
          eyebrow="Administration"
          title="Admin dashboard"
        />
        <ErrorState
          description="The team summary could not be loaded. Confirm the company timezone is configured and try again."
          onRetry={() => {
            void team.refetch()
            void review.refetch()
            void corrections.refetch()
            void extensions.refetch()
            void overdue.refetch()
          }}
          title="Team summary unavailable"
        />
      </div>
    )
  }

  const employees = team.data.content
  const working = employees.filter(
    (item) => item.attendance.state === 'WORKING' || item.attendance.state === 'ON_BREAK',
  ).length
  const completed = employees.filter((item) => item.attendance.state === 'COMPLETED').length
  const notStarted = employees.filter((item) => item.attendance.state === 'NOT_STARTED').length
  const needsReview = review.data.needsReviewCount
  const lateToday = employees.filter((item) => item.attendance.metrics?.late).length
  const missingSignOut = employees.filter(
    (item) => item.attendance.clockInAtUtc && !item.attendance.clockOutAtUtc,
  ).length
  const activeBreaks = employees.filter((item) =>
    item.attendance.breaks.some((attendanceBreak) => attendanceBreak.endedAtUtc === null),
  ).length
  const breaksOverLimit = employees.filter(
    (item) => item.attendance.metrics?.breakTone === 'RED',
  ).length
  const absentToday = employees.filter(
    (item) => item.attendance.dayResultStatus === 'ABSENT',
  ).length
  const leaveToday = employees.filter((item) => item.attendance.dayType === 'LEAVE').length
  const overtimeToday = employees.filter(
    (item) => (item.attendance.metrics?.overtimeSeconds ?? 0) > 0,
  ).length
  const exceptions = employees.filter(
    (item) =>
      item.attendance.incomplete ||
      item.attendance.needsReview ||
      item.attendance.dayResultStatus === 'NEEDS_REVIEW',
  ).length
  const pendingCorrections = (corrections.data?.content ?? []).filter(
    (item) => item.status === 'PENDING',
  ).length
  const pendingExtensions = (extensions.data?.content ?? []).filter(
    (item) => item.status === 'PENDING',
  ).length
  const pendingApprovals = pendingCorrections + pendingExtensions

  const reviewQueue = [...employees]
    .filter((item) => item.attendance.state !== 'NOT_STARTED')
    .sort((a, b) => b.attendance.workedSeconds - a.attendance.workedSeconds)
    .slice(0, 6)

  const glance = [
    { label: 'Missing sign-out', value: missingSignOut, tone: missingSignOut > 0 ? 'text-amber-700' : 'text-slate-700' },
    { label: 'Active breaks', value: activeBreaks, tone: activeBreaks > 0 ? 'text-sky-700' : 'text-slate-700' },
    { label: 'Breaks over limit', value: breaksOverLimit, tone: breaksOverLimit > 0 ? 'text-red-700' : 'text-slate-700' },
    { label: 'Leave today', value: leaveToday, tone: 'text-sky-700' },
    { label: 'Overtime today', value: overtimeToday, tone: 'text-slate-700' },
    { label: 'Exceptions', value: exceptions, tone: exceptions > 0 ? 'text-red-700' : 'text-slate-700' },
    { label: 'Needs review', value: needsReview, tone: needsReview > 0 ? 'text-amber-700' : 'text-slate-700' },
    { label: 'Overdue tasks', value: overdue.data?.totalElements ?? 0, tone: (overdue.data?.totalElements ?? 0) > 0 ? 'text-red-700' : 'text-slate-700' },
    { label: 'Completed today', value: completed, tone: 'text-emerald-700' },
    { label: 'Not started', value: notStarted, tone: 'text-slate-700' },
  ] as const

  return (
    <div>
      <PageHeader
        actions={
          <>
            <LinkButton icon={Users} to="/team" variant="secondary">
              Team attendance
            </LinkButton>
            <LinkButton icon={ShieldCheck} to="/approvals" variant="primary">
              Approvals
            </LinkButton>
          </>
        }
        description={`A live read on your team’s attendance and the records waiting for a decision, ${user.loginId}.`}
        eyebrow="Administration"
        title="Admin dashboard"
      />

      <section aria-label="Team summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail={`${notStarted} not started yet`}
          icon={Users}
          label="Active employees"
          tone="brand"
          value={String(team.data.totalElements)}
        />
        <DashboardStatCard
          detail="Signed in or on break"
          icon={UserRoundCheck}
          label="Working now"
          tone="success"
          value={String(working)}
        />
        <DashboardStatCard
          detail="Sign-in after shift start + grace"
          icon={AlertTriangle}
          label="Late today"
          tone={lateToday > 0 ? 'danger' : 'neutral'}
          value={String(lateToday)}
        />
        <DashboardStatCard
          detail="Absent day results recorded"
          icon={CalendarDays}
          label="Absent today"
          tone={absentToday > 0 ? 'danger' : 'neutral'}
          value={String(absentToday)}
        />
      </section>

      {pendingApprovals > 0 && (
        <div className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3.5">
          <div className="flex items-start gap-3">
            <span className="inline-flex size-9 shrink-0 items-center justify-center rounded-lg bg-white text-amber-600 ring-1 ring-inset ring-amber-200">
              <ShieldCheck aria-hidden="true" className="size-[18px]" />
            </span>
            <div>
              <p className="text-sm font-semibold text-amber-950">
                {pendingApprovals} request{pendingApprovals === 1 ? '' : 's'} awaiting a decision
              </p>
              <p className="mt-0.5 text-[13px] text-amber-800/80">
                {pendingCorrections} correction{pendingCorrections === 1 ? '' : 's'} ·{' '}
                {pendingExtensions} extension{pendingExtensions === 1 ? '' : 's'}
              </p>
            </div>
          </div>
          <LinkButton size="sm" to="/approvals" variant="secondary">
            Open approvals
          </LinkButton>
        </div>
      )}

      <div className="mt-5 grid gap-5 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
        <div className="min-w-0 space-y-5">
          <Card>
            <CardHeader
              description="Operational signals for today, all from the team attendance response."
              icon={Activity}
              title="Today at a glance"
            />
            <CardBody>
              <dl className="grid gap-2 sm:grid-cols-2 xl:grid-cols-3">
                {glance.map((entry) => (
                  <div
                    className="flex items-center justify-between gap-3 rounded-lg border border-slate-100 px-3 py-2"
                    key={entry.label}
                  >
                    <dt className="text-[12px] text-slate-500">{entry.label}</dt>
                    <dd className={`text-sm font-semibold tabular ${entry.tone}`}>{entry.value}</dd>
                  </div>
                ))}
              </dl>
              <p className="mt-3 text-xs leading-5 text-slate-500">
                Totals come from the paged team attendance response; overdue tasks from the
                read-only overdue assignments endpoint.
              </p>
            </CardBody>
          </Card>

          <div>
            <div className="mb-3 flex flex-wrap items-end justify-between gap-2">
              <div>
                <h2 className="text-[15px] font-semibold tracking-tight text-ink">Team snapshot</h2>
                <p className="mt-0.5 text-[13px] text-muted">Today at a glance, ordered by recorded time.</p>
              </div>
              <Link
                className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
                to="/team"
              >
                View all
                <ArrowRight aria-hidden="true" className="size-3.5" />
              </Link>
            </div>
            <DataTable
              caption="Team attendance snapshot"
              columns={[
                {
                  id: 'employee',
                  header: 'Employee',
                  cell: (item: TeamAttendanceItem) => (
                    <div className="flex min-w-0 items-center gap-2.5">
                      <Avatar name={item.employeeName} size="sm" />
                      <div className="min-w-0">
                        <p className="truncate text-[13px] font-semibold text-ink">{item.employeeName}</p>
                        <p className="truncate text-[11px] text-slate-500">
                          {item.employeeCode}
                          {item.department ? ` · ${item.department}` : ''}
                        </p>
                      </div>
                    </div>
                  ),
                },
                {
                  id: 'status',
                  header: 'Status',
                  cell: (item: TeamAttendanceItem) => (
                    <div className="flex flex-col items-start gap-1">
                      <StatusBadge status={item.attendance.state} />
                      {item.attendance.dayResultStatus && (
                        <StatusBadge status={item.attendance.dayResultStatus} />
                      )}
                    </div>
                  ),
                },
                {
                  id: 'workday',
                  header: 'Workday',
                  cell: (item: TeamAttendanceItem) => (
                    <span className="whitespace-nowrap text-[13px] text-slate-600">
                      {formatShortDate(item.attendance.workday)}
                    </span>
                  ),
                },
                {
                  id: 'worked',
                  header: 'Net work',
                  cell: (item: TeamAttendanceItem) => (
                    <span className="whitespace-nowrap text-[13px] font-medium text-slate-700 tabular">
                      {formatDuration(item.attendance.workedSeconds)}
                    </span>
                  ),
                },
              ]}
              data={reviewQueue}
              emptyDescription="Active employees and their attendance will appear here."
              emptyTitle="No attendance to show yet"
              getRowKey={(item) => item.employeeId}
              minWidthClassName="min-w-[640px]"
            />
            <Pager
              label="employees"
              onPageChange={setTeamPage}
              page={team.data.page}
              size={team.data.size}
              totalElements={team.data.totalElements}
              totalPages={team.data.totalPages}
            />
          </div>
        </div>

        <div className="space-y-5">
          <Card>
            <CardHeader
              description="Jump straight to the tools you use most."
              icon={Activity}
              title="Operations"
            />
            <CardBody className="grid gap-2 sm:grid-cols-2 xl:grid-cols-1">
              {quickLinks.map(({ description, icon: Icon, title, to }) => (
                <Link
                  className="group flex items-start gap-3 rounded-xl border border-slate-100 px-3 py-2.5 transition hover:border-slate-200 hover:bg-slate-50/70 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
                  key={to}
                  to={to}
                >
                  <span className="mt-0.5 inline-flex size-8 shrink-0 items-center justify-center rounded-lg bg-brand-50 text-brand-600 transition group-hover:bg-brand-100">
                    <Icon aria-hidden="true" className="size-4" />
                  </span>
                  <span className="min-w-0">
                    <span className="block text-[13px] font-semibold text-ink">{title}</span>
                    <span className="mt-0.5 block text-[11px] leading-4 text-slate-500">
                      {description}
                    </span>
                  </span>
                </Link>
              ))}
            </CardBody>
          </Card>

          <Card className="border-brand-100 bg-gradient-to-br from-brand-50 via-white to-white">
            <CardBody>
              <div className="flex items-center gap-2.5">
                <span className="inline-flex size-9 items-center justify-center rounded-lg bg-white text-brand-600 ring-1 ring-inset ring-brand-100">
                  <Clock3 aria-hidden="true" className="size-[18px]" />
                </span>
                <div>
                  <p className="text-[13px] font-semibold text-ink">Attendance today</p>
                  <p className="text-[11px] text-slate-500">
                    {employees[0]?.attendance.workday
                      ? formatShortDate(employees[0].attendance.workday)
                      : 'No attendance yet'}
                  </p>
                </div>
              </div>
              <dl className="mt-4 space-y-2 text-[13px]">
                {(
                  [
                    ['Working now', working],
                    ['On break', activeBreaks],
                    ['Completed', completed],
                    ['Not started', notStarted],
                  ] as const
                ).map(([label, value]) => (
                  <div className="flex items-center justify-between gap-3" key={label}>
                    <dt className="text-slate-500">{label}</dt>
                    <dd className="font-semibold text-ink tabular">{value}</dd>
                  </div>
                ))}
              </dl>
              <Link
                className="mt-4 flex items-center justify-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-semibold text-slate-600 transition hover:bg-slate-50"
                to="/audit"
              >
                <Activity aria-hidden="true" className="size-3.5" />
                Open audit history
              </Link>
            </CardBody>
          </Card>

          <Card>
            <CardHeader description="Break discipline today." icon={Coffee} title="Break watch" />
            <CardBody className="space-y-2 text-[13px]">
              <div className="flex items-center justify-between gap-3">
                <span className="text-slate-500">Active breaks</span>
                <span className="font-semibold text-ink tabular">{activeBreaks}</span>
              </div>
              <div className="flex items-center justify-between gap-3">
                <span className="text-slate-500">Over the allowance</span>
                <span className={`font-semibold tabular ${breaksOverLimit > 0 ? 'text-red-700' : 'text-ink'}`}>
                  {breaksOverLimit}
                </span>
              </div>
            </CardBody>
          </Card>

          <Card>
            <CardHeader
              action={
                <Link
                  className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
                  to="/tasks/manage"
                >
                  Manage
                  <ArrowRight aria-hidden="true" className="size-3.5" />
                </Link>
              }
              description="Assignments past their effective due date."
              icon={AlertTriangle}
              title="Overdue tasks"
            />
            <CardBody className="space-y-2">
              {(overdue.data?.content.length ?? 0) === 0 ? (
                <p className="rounded-lg border border-dashed border-slate-200 px-3 py-5 text-center text-[13px] text-muted">
                  No overdue task assignments.
                </p>
              ) : (
                overdue.data?.content.slice(0, 5).map((assignment) => (
                  <div
                    className="flex items-start justify-between gap-3 rounded-lg border border-slate-100 px-3 py-2"
                    key={assignment.id}
                  >
                    <div className="min-w-0">
                      <p className="truncate text-[12px] font-semibold text-ink">
                        {assignment.taskTitleSnapshot}
                      </p>
                      <p className="text-[11px] text-slate-500">{assignment.employeeName}</p>
                    </div>
                    <span className="shrink-0 text-[11px] font-medium text-red-700">
                      {assignment.effectiveDueOn
                        ? formatShortDate(assignment.effectiveDueOn)
                        : 'Overdue'}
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
