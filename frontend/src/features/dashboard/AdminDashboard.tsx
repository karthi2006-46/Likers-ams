import { useQuery } from '@tanstack/react-query'
import {
  Activity,
  ArrowRight,
  CalendarDays,
  CheckSquare,
  ClipboardList,
  Clock3,
  FileBarChart,
  ShieldCheck,
  UserRound,
  UserRoundCheck,
  Users,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import {
  getAttendanceReviewSummary,
  getTeamAttendance,
  type TeamAttendanceItem,
} from '../../api/attendance'
import { useSession } from '../../app/session'
import { Avatar } from '../../components/ui/Avatar'
import { StatusBadge } from '../../components/ui/Badge'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { formatDuration, formatShortDate } from '../../lib/format'

const quickLinks = [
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
]

export function AdminDashboard() {
  const { user } = useSession()
  const team = useQuery({ queryKey: ['attendance', 'team'], queryFn: getTeamAttendance })
  const review = useQuery({
    queryKey: ['attendance', 'review-summary'],
    queryFn: getAttendanceReviewSummary,
  })

  if (team.isPending || review.isPending) return <PageLoading label="Loading team attendance…" />

  if (team.isError || review.isError) {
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
  const reviewQueue = [...employees]
    .filter((item) => item.attendance.state !== 'NOT_STARTED')
    .sort((a, b) => b.attendance.workedSeconds - a.attendance.workedSeconds)
    .slice(0, 6)

  return (
    <div>
      <PageHeader
        actions={
          <>
            <LinkButton icon={Users} to="/team" variant="secondary">
              Team attendance
            </LinkButton>
            <LinkButton icon={ShieldCheck} to="/reviews" variant="primary">
              Review queue
            </LinkButton>
          </>
        }
        description={`A live read on ${user.loginId === 'ADMIN' ? 'your' : 'your'} team’s attendance and the records waiting for review.`}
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
          detail="Clocked in or on break"
          icon={UserRoundCheck}
          label="Working now"
          tone="success"
          value={String(working)}
        />
        <DashboardStatCard
          detail="Sessions finished today"
          icon={ClipboardList}
          label="Completed today"
          tone="info"
          value={String(completed)}
        />
        <DashboardStatCard
          detail={needsReview === 0 ? 'Nothing needs attention' : 'Flagged for admin review'}
          icon={ShieldCheck}
          label="Needs review"
          tone={needsReview > 0 ? 'warning' : 'neutral'}
          value={String(needsReview)}
        />
      </section>

      {needsReview > 0 && (
        <div className="mt-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3.5">
          <div className="flex items-start gap-3">
            <span className="inline-flex size-9 shrink-0 items-center justify-center rounded-lg bg-white text-amber-600 ring-1 ring-inset ring-amber-200">
              <ShieldCheck aria-hidden="true" className="size-[18px]" />
            </span>
            <div>
              <p className="text-sm font-semibold text-amber-950">
                {needsReview} attendance record{needsReview === 1 ? '' : 's'} need review
              </p>
              <p className="mt-0.5 text-[13px] text-amber-800/80">
                Review employee explanations and correct timestamps with an audit reason.
              </p>
            </div>
          </div>
          <LinkButton size="sm" to="/reviews" variant="secondary">
            Open review queue
          </LinkButton>
        </div>
      )}

      <div className="mt-5 grid gap-5 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
        <div className="min-w-0">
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
                cell: (item: TeamAttendanceItem) => <StatusBadge status={item.attendance.state} />,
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
          <p className="mt-3 text-xs leading-5 text-slate-500">
            Status is derived from each employee’s single daily session. Missing sessions are not
            inferred as absences.
          </p>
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
                  <p className="text-[11px] text-slate-500">{formatShortDate(employees[0]?.attendance.workday ?? new Date().toISOString().slice(0, 10))}</p>
                </div>
              </div>
              <dl className="mt-4 space-y-2 text-[13px]">
                {(
                  [
                    ['Working now', working],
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
        </div>
      </div>
    </div>
  )
}
