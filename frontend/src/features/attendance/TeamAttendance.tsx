import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CalendarDays,
  ClipboardList,
  Coffee,
  Flag,
  SearchCheck,
  ShieldCheck,
  UserRoundCheck,
  Users,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  getAttendanceReviewSummary,
  getTeamAttendance,
  type TeamAttendanceItem,
} from '../../api/attendance'
import { flagAttendanceForReview } from '../../api/attendanceReviews'
import { Avatar } from '../../components/ui/Avatar'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { TextareaField } from '../../components/ui/Form'
import { LinkButton } from '../../components/ui/LinkButton'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pager } from '../../components/ui/Pager'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { formatDuration, formatShortDate, formatTimestamp } from '../../lib/format'

const statusOptions = [
  { label: 'All statuses', value: 'ALL' },
  { label: 'Working', value: 'WORKING' },
  { label: 'On break', value: 'ON_BREAK' },
  { label: 'Completed', value: 'COMPLETED' },
  { label: 'Not started', value: 'NOT_STARTED' },
]

export default function TeamAttendance() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('ALL')
  const [page, setPage] = useState(0)
  const [flagTarget, setFlagTarget] = useState<TeamAttendanceItem | null>(null)
  const [flagReason, setFlagReason] = useState('')
  const [flagError, setFlagError] = useState<string | null>(null)

  const team = useQuery({
    queryKey: ['attendance', 'team', page],
    queryFn: () => getTeamAttendance(page),
  })
  const review = useQuery({
    queryKey: ['attendance', 'review-summary'],
    queryFn: getAttendanceReviewSummary,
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

  const flag = useMutation({
    mutationFn: () => {
      if (!flagTarget?.attendance.id) throw new Error('This attendance session cannot be flagged.')
      return flagAttendanceForReview(flagTarget.attendance.id, flagReason)
    },
    onSuccess: async () => {
      toast({
        title: 'Attendance flagged for review',
        description: 'The employee will see this record in their review queue.',
        tone: 'success',
      })
      setFlagTarget(null)
      setFlagReason('')
      setFlagError(null)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['attendance', 'reviews'] }),
        queryClient.invalidateQueries({ queryKey: ['attendance', 'review-summary'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      ])
    },
    onError: () => setFlagError('This record could not be flagged. Refresh and try again.'),
  })

  if (team.isPending || review.isPending) {
    return <PageLoading label="Loading team attendance…" />
  }

  if (team.isError || review.isError) {
    return (
      <div>
        <PageHeader
          description="A live view of every active employee's single daily attendance session."
          eyebrow="Team"
          title="Team attendance"
        />
        <ErrorState
          description="The team snapshot could not be loaded. Confirm the company timezone is configured and try again."
          onRetry={() => {
            void team.refetch()
            void review.refetch()
          }}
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
  const needsReview = review.data.needsReviewCount

  return (
    <div>
      <PageHeader
        actions={
          <>
            <LinkButton icon={ShieldCheck} to="/reviews" variant="secondary">
              Review queue
            </LinkButton>
            <LinkButton icon={ClipboardList} to="/reports" variant="primary">
              Attendance report
            </LinkButton>
          </>
        }
        description="Every active employee has one attendance session per workday. Status is derived from that session — missing sessions are never inferred as absences."
        eyebrow="Team"
        meta={
          <>
            <StatusBadge status="ACTIVE" label={`${employees.length} active employees`} />
            {needsReview > 0 && (
              <StatusBadge status="PENDING" label={`${needsReview} need review`} />
            )}
          </>
        }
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
        <DashboardStatCard
          detail={needsReview === 0 ? 'Nothing waiting' : 'Flagged for admin review'}
          icon={ShieldCheck}
          label="Needs review"
          tone={needsReview > 0 ? 'warning' : 'neutral'}
          value={String(needsReview)}
        />
      </section>

      <Card className="mt-5">
        <CardHeader
          action={
            <Link
              className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
              to="/reviews"
            >
              <SearchCheck aria-hidden="true" className="size-3.5" />
              Open review queue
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
                  <StatusBadge status={item.attendance.state} />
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
              {
                id: 'actions',
                header: <span className="sr-only">Actions</span>,
                className: 'text-right',
                headerClassName: 'text-right',
                cell: (item: TeamAttendanceItem) => (
                  <div className="flex justify-end">
                    {item.attendance.state === 'COMPLETED' && item.attendance.id !== null ? (
                      <Button
                        icon={Flag}
                        onClick={() => {
                          setFlagTarget(item)
                          setFlagReason('')
                          setFlagError(null)
                        }}
                        size="sm"
                        variant="ghost"
                      >
                        Flag
                      </Button>
                    ) : (
                      <span className="px-2 text-xs text-slate-300">—</span>
                    )}
                  </div>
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
          <p className="text-xs leading-5 text-slate-500">
            Flagging a completed session opens an explanation request for the employee and keeps
            the original timestamps until an admin correction is recorded.
          </p>
        </CardBody>
      </Card>

      <Modal
        description={
          flagTarget
            ? `${flagTarget.employeeName} · ${formatShortDate(flagTarget.attendance.workday)}`
            : undefined
        }
        footer={
          <>
            <Button
              disabled={flag.isPending}
              onClick={() => setFlagTarget(null)}
              variant="secondary"
            >
              Cancel
            </Button>
            <Button
              disabled={!flagReason.trim()}
              isLoading={flag.isPending}
              onClick={() => flag.mutate()}
              variant="primary"
            >
              Send for review
            </Button>
          </>
        }
        onClose={() => setFlagTarget(null)}
        open={flagTarget !== null}
        size="sm"
        title="Flag attendance for review"
      >
        <div className="space-y-4">
          <p className="rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-[13px] leading-5 text-amber-800">
            The employee will be asked for an explanation. Their original clock times are kept
            until a correction is saved with a reason.
          </p>
          <TextareaField
            data-autofocus
            error={flagError ?? undefined}
            hint="Required. This reason is shared with the employee and kept in the audit history."
            id="flag-reason"
            label="Review reason"
            maxLength={500}
            onChange={(event) => setFlagReason(event.target.value)}
            placeholder="Explain what needs verification"
            required
            value={flagReason}
          />
        </div>
      </Modal>
    </div>
  )
}
