import { useQuery } from '@tanstack/react-query'
import {
  CalendarDays,
  CalendarRange,
  ClipboardList,
  Clock3,
  Coffee,
  Eye,
  Timer,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import {
  getAttendanceHistory,
  type AttendanceRecord,
  type AttendanceState,
} from '../../api/attendance'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import {
  formatDuration,
  formatDurationPrecise,
  formatShortDate,
  formatTimestamp,
  formatWorkday,
} from '../../lib/format'

const statusOptions = [
  { label: 'All records', value: 'ALL' },
  { label: 'Completed', value: 'COMPLETED' },
  { label: 'Working', value: 'WORKING' },
  { label: 'On break', value: 'ON_BREAK' },
  { label: 'Not started', value: 'NOT_STARTED' },
]

const stateCopy: Record<AttendanceState, string> = {
  NOT_STARTED: 'No session was started for this workday.',
  WORKING: 'This session is still open and being counted.',
  ON_BREAK: 'A break is currently in progress.',
  COMPLETED: 'This workday is complete.',
}

export default function MyAttendance() {
  const { toast } = useToast()
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('ALL')
  const [selected, setSelected] = useState<AttendanceRecord | null>(null)

  const history = useQuery({
    queryKey: ['attendance', 'history'],
    queryFn: getAttendanceHistory,
  })

  const records = history.data?.content ?? []
  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase()
    return records.filter((record) => {
      const matchesStatus = status === 'ALL' || record.state === status
      const matchesSearch =
        !needle ||
        `${record.workday} ${formatShortDate(record.workday)}`.toLowerCase().includes(needle)
      return matchesStatus && matchesSearch
    })
  }, [records, search, status])

  if (history.isPending) return <PageLoading label="Loading your attendance…" />

  if (history.isError) {
    return (
      <div>
        <PageHeader
          description="Your daily attendance sessions, straight from the server."
          eyebrow="My time"
          title="My attendance"
        />
        <ErrorState
          description="Your attendance history could not be loaded. Check your connection and try again."
          onRetry={() => void history.refetch()}
          title="Attendance history unavailable"
        />
      </div>
    )
  }

  const completed = records.filter((record) => record.state === 'COMPLETED').length
  const totalWorked = records.reduce((sum, record) => sum + record.workedSeconds, 0)
  const totalBreak = records.reduce((sum, record) => sum + record.breakSeconds, 0)

  return (
    <div>
      <PageHeader
        actions={
          <Button
            icon={ClipboardList}
            onClick={() =>
              toast({
                title: 'Attendance is recorded on the server',
                description:
                  'Each workday has one session. Breaks are excluded from net work time.',
                tone: 'info',
              })
            }
            variant="secondary"
          >
            How records work
          </Button>
        }
        description="One attendance session per workday, ordered newest first. Breaks are excluded from net work time."
        eyebrow="My time"
        meta={
          <>
            <StatusBadge status="ACTIVE" label={`${records.length} recent sessions`} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarRange aria-hidden="true" className="size-3.5 text-slate-400" />
              Latest {history.data?.size ?? 31} days
            </span>
          </>
        }
        title="My attendance"
      />

      <section aria-label="Attendance summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail="Sessions in this window"
          icon={CalendarDays}
          label="Recorded"
          tone="brand"
          value={String(records.length)}
        />
        <DashboardStatCard
          detail="Sessions closed out"
          icon={ClipboardList}
          label="Completed"
          tone="success"
          value={String(completed)}
        />
        <DashboardStatCard
          detail="Breaks excluded"
          icon={Timer}
          label="Net work time"
          tone="info"
          value={formatDuration(totalWorked)}
        />
        <DashboardStatCard
          detail="Tracked separately"
          icon={Coffee}
          label="Break time"
          tone="warning"
          value={formatDuration(totalBreak)}
        />
      </section>

      <Card className="mt-5">
        <CardHeader
          description="Search by workday or narrow the table to a single session state."
          icon={Clock3}
          title="Attendance records"
        />
        <CardBody className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_13rem]">
            <SearchInput
              label="Search attendance records"
              onValueChange={setSearch}
              placeholder="Search by workday"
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
            caption="Your attendance history"
            columns={[
              {
                id: 'workday',
                header: 'Workday',
                cell: (record: AttendanceRecord) => (
                  <div>
                    <p className="whitespace-nowrap text-[13px] font-semibold text-ink">
                      {formatWorkday(record.workday)}
                    </p>
                    <p className="text-[11px] text-slate-500 tabular">{record.workday}</p>
                  </div>
                ),
              },
              {
                id: 'in',
                header: 'Clock in',
                cell: (record: AttendanceRecord) => (
                  <span className="whitespace-nowrap text-[13px] text-slate-600 tabular">
                    {formatTimestamp(record.clockInAtUtc, record.timezoneId)}
                  </span>
                ),
              },
              {
                id: 'out',
                header: 'Clock out',
                cell: (record: AttendanceRecord) => (
                  <span className="whitespace-nowrap text-[13px] text-slate-600 tabular">
                    {formatTimestamp(record.clockOutAtUtc, record.timezoneId)}
                  </span>
                ),
              },
              {
                id: 'worked',
                header: 'Net work',
                cell: (record: AttendanceRecord) => (
                  <span className="whitespace-nowrap text-[13px] font-semibold text-slate-700 tabular">
                    {formatDuration(record.workedSeconds)}
                  </span>
                ),
              },
              {
                id: 'break',
                header: 'Breaks',
                cell: (record: AttendanceRecord) => (
                  <span className="whitespace-nowrap text-[13px] text-slate-600 tabular">
                    {formatDuration(record.breakSeconds)}
                  </span>
                ),
              },
              {
                id: 'state',
                header: 'State',
                cell: (record: AttendanceRecord) => <StatusBadge status={record.state} />,
              },
              {
                id: 'actions',
                header: <span className="sr-only">Actions</span>,
                className: 'text-right',
                headerClassName: 'text-right',
                cell: (record: AttendanceRecord) => (
                  <div className="flex justify-end">
                    <Button
                      icon={Eye}
                      onClick={() => setSelected(record)}
                      size="sm"
                      variant="ghost"
                    >
                      Details
                    </Button>
                  </div>
                ),
              },
            ]}
            data={filtered}
            emptyDescription={
              records.length === 0
                ? 'Clock in from your dashboard to create the first session.'
                : 'No record matches the current search and status filter.'
            }
            emptyIcon={CalendarDays}
            emptyTitle={records.length === 0 ? 'No attendance yet' : 'No matching records'}
            getRowKey={(record) => record.id ?? record.workday}
            minWidthClassName="min-w-[920px]"
          />
          <p className="text-xs leading-5 text-slate-500">
            Missing sessions are not created automatically and are not treated as absences in this
            view.
          </p>
        </CardBody>
      </Card>

      <Modal
        description={selected ? formatWorkday(selected.workday) : undefined}
        onClose={() => setSelected(null)}
        open={selected !== null}
        size="md"
        title="Attendance session"
      >
        {selected && (
          <div className="space-y-5">
            <div className="flex flex-wrap items-center gap-2">
              <StatusBadge status={selected.state} />
              <span className="text-[13px] text-slate-500">{stateCopy[selected.state]}</span>
            </div>

            <dl className="grid gap-3 sm:grid-cols-2">
              {[
                ['Clock in', formatTimestamp(selected.clockInAtUtc, selected.timezoneId)],
                ['Clock out', formatTimestamp(selected.clockOutAtUtc, selected.timezoneId)],
                ['Net work', formatDurationPrecise(selected.workedSeconds)],
                ['Break time', formatDurationPrecise(selected.breakSeconds)],
              ].map(([label, value]) => (
                <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5" key={label}>
                  <dt className="text-[11px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                    {label}
                  </dt>
                  <dd className="mt-1 text-sm font-semibold text-ink tabular">{value}</dd>
                </div>
              ))}
            </dl>

            <div>
              <h3 className="text-[13px] font-semibold text-ink">Breaks</h3>
              {selected.breaks.length === 0 ? (
                <p className="mt-2 rounded-lg border border-dashed border-slate-200 px-3.5 py-3 text-[13px] text-muted">
                  No breaks were recorded for this session.
                </p>
              ) : (
                <ul className="mt-2 divide-y divide-slate-100 rounded-xl border border-slate-200">
                  {selected.breaks.map((item, index) => (
                    <li
                      className="flex flex-wrap items-center justify-between gap-2 px-3.5 py-2.5"
                      key={item.id}
                    >
                      <span className="inline-flex items-center gap-2 text-[13px] text-slate-600">
                        <Coffee aria-hidden="true" className="size-3.5 text-amber-500" />
                        Break {index + 1} ·{' '}
                        {formatTimestamp(item.startedAtUtc, selected.timezoneId)} –{' '}
                        {item.endedAtUtc
                          ? formatTimestamp(item.endedAtUtc, selected.timezoneId)
                          : 'In progress'}
                      </span>
                      <span className="text-xs font-semibold text-slate-500 tabular">
                        {formatDuration(item.durationSeconds)}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <p className="text-[11px] leading-5 text-slate-400">
              Times are shown in {selected.timezoneId}. Corrections are made by an administrator
              with a recorded reason.
            </p>
          </div>
        )}
      </Modal>
    </div>
  )
}
