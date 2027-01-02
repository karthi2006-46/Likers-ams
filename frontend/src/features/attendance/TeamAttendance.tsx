import { useQuery } from '@tanstack/react-query'
import {
  CalendarDays,
  ClipboardList,
  Coffee,
  SearchCheck,
  ShieldCheck,
  UserRoundCheck,
  Users,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { getTeamAttendance, type TeamAttendanceItem } from '../../api/attendance'
import { Avatar } from '../../components/ui/Avatar'
import { StatusBadge } from '../../components/ui/Badge'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pager } from '../../components/ui/Pager'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { formatDuration, formatShortDate, formatTimestamp } from '../../lib/format'

const statusOptions = [
  { label: 'All statuses', value: 'ALL' },
  { label: 'Working', value: 'WORKING' },
  { label: 'On break', value: 'ON_BREAK' },
  { label: 'Completed', value: 'COMPLETED' },
  { label: 'Not started', value: 'NOT_STARTED' },
]

export default function TeamAttendance() {
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('ALL')
  const [page, setPage] = useState(0)

  const team = useQuery({
    queryKey: ['attendance', 'team', page],
    queryFn: () => getTeamAttendance(page),
  })

  const employees = team.data?.content ?? []
  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase()
    return employees.filter((item) => {
      const matchesStatus = status === 'ALL' || item.attendance.state === status
      const matchesSearch =
        !needle ||
        `${item.employeeName} ${item.employeeCode} ${item.department ?? ''}`
          .toLowerCase()
          .includes(needle)
      return matchesStatus && matchesSearch
    })
  }, [employees, search, status])

  if (team.isPending) {
    return <PageLoading label="Loading team attendance…" />
  }

  if (team.isError) {
    return (
      <div>
        <PageHeader
          description="A live view of every active employee's single daily attendance session."
          eyebrow="Team"
          title="Team attendance"
        />
        <ErrorState
          description="The team snapshot could not be loaded. Confirm the company timezone is configured and try again."
          onRetry={() => void team.refetch()}
          title="Team attendance unavailable"
        />
      </div>
    )
  }

  const working = employees.filter(
    (item) => item.attendance.state === 'WORKING' || item.attendance.state === 'ON_BREAK',
  ).length
  const onBreak = employees.filter((item) => item.attendance.state === 'ON_BREAK').length
  const completed = employees.filter((item) => item.attendance.state === 'COMPLETED').length

  return (
    <div>
      <PageHeader
        actions={
          <>
            <LinkButton icon={ShieldCheck} to="/approvals" variant="secondary">
              Approvals
            </LinkButton>
            <LinkButton icon={ClipboardList} to="/reports" variant="primary">
              Attendance report
            </LinkButton>
          </>
        }
        description="Every active employee has one attendance session per workday. Status is derived from that session — missing sessions are never inferred as absences."
        eyebrow="Team"
        meta={<StatusBadge status="ACTIVE" label={`${employees.length} active employees`} />}
        title="Team attendance"
      />

      <section aria-label="Team summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail="Active employee accounts"
          icon={Users}
          label="Team size"
          tone="brand"
          value={String(team.data.totalElements)}
        />
        <DashboardStatCard
          detail={`${onBreak} currently on break`}
          icon={UserRoundCheck}
          label="Clocked in"
          tone="success"
          value={String(working)}
        />
        <DashboardStatCard
          detail="Sessions finished today"
          icon={ClipboardList}
          label="Completed"
          tone="info"
          value={String(completed)}
        />
      </section>

      <Card className="mt-5">
        <CardHeader
          action={
            <Link
              className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
              to="/approvals"
            >
              <SearchCheck aria-hidden="true" className="size-3.5" />
              Open approvals
            </Link>
          }
          description="Search the live roster and narrow by attendance state."
          icon={CalendarDays}
          title="Live roster"
        />
        <CardBody className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_13rem]">
            <SearchInput
              label="Search team attendance"
              onValueChange={setSearch}
              placeholder="Search name, code or department"
              value={search}
            />
            <FilterDropdown
              label="Status"
              onChange={setStatus}
              options={statusOptions}
              value={status}
            />
          </div>

          <DataTable
            caption="Team attendance roster"
            columns={[
              {
                id: 'employee',
                header: 'Employee',
                cell: (item: TeamAttendanceItem) => (
                  <div className="flex min-w-0 items-center gap-2.5">
                    <Avatar name={item.employeeName} size="sm" />
                    <div className="min-w-0">
                      <p className="truncate text-[13px] font-semibold text-ink">
                        {item.employeeName}
                      </p>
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
                id: 'window',
                header: 'Today',
                cell: (item: TeamAttendanceItem) => (
                  <div className="whitespace-nowrap text-[12px] leading-5 text-slate-600">
                    <p>
                      {formatTimestamp(item.attendance.clockInAtUtc, item.attendance.timezoneId)}{' '}
                      <span className="text-slate-300">→</span>{' '}
                      {formatTimestamp(item.attendance.clockOutAtUtc, item.attendance.timezoneId)}
                    </p>
                    <p className="text-[11px] text-slate-400">
                      {formatShortDate(item.attendance.workday)}
                      {item.attendance.metrics?.scheduleMissing
                        ? ' · No schedule assigned'
                        : ''}
                    </p>
                  </div>
                ),
              },
              {
                id: 'work',
                header: 'Net work',
                cell: (item: TeamAttendanceItem) => (
                  <span className="whitespace-nowrap text-[13px] font-semibold text-slate-700 tabular">
                    {formatDuration(item.attendance.workedSeconds)}
                  </span>
                ),
              },
              {
                id: 'breaks',
                header: 'Break',
                cell: (item: TeamAttendanceItem) => (
                  <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-[12px] text-slate-500 tabular">
                    <Coffee aria-hidden="true" className="size-3.5 text-amber-500" />
                    {formatDuration(item.attendance.breakSeconds)}
                  </span>
                ),
              },
            ]}
            data={filtered}
            emptyDescription={
              employees.length === 0
                ? 'Active employee accounts will appear here once they exist.'
                : 'No employee matches the current search and status filter.'
            }
            emptyIcon={Users}
            emptyTitle={employees.length === 0 ? 'No active employees' : 'No matches'}
            getRowKey={(item) => item.employeeId}
            minWidthClassName="min-w-[880px]"
          />
          <Pager
            label="employees"
            onPageChange={setPage}
            page={team.data?.page ?? 0}
            size={team.data?.size ?? 100}
            totalElements={team.data?.totalElements ?? 0}
            totalPages={team.data?.totalPages ?? 0}
          />
        </CardBody>
      </Card>
    </div>
  )
}
