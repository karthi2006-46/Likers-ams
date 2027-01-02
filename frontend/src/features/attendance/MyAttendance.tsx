import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CalendarDays,
  CalendarRange,
  ClipboardList,
  Clock3,
  Coffee,
  Eye,
  FileClock,
  Plus,
  Timer,
  XCircle,
} from 'lucide-react'
import { useMemo, useState, type ChangeEvent } from 'react'
import {
  cancelCorrection,
  getAttendanceHistory,
  listMyCorrections,
  submitCorrection,
  type AttendanceRecord,
  type AttendanceState,
  type CorrectionRequest,
  type CorrectionRequestType,
} from '../../api/attendance'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import { DateField, SelectField, TextareaField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { SearchInput } from '../../components/ui/SearchInput'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { TabPanel, Tabs } from '../../components/ui/Tabs'
import { useToast } from '../../components/ui/Toast'
import {
  formatDuration,
  formatDurationPrecise,
  formatLateMinutes,
  formatScheduleTime,
  formatShortDate,
  formatTimestamp,
  formatWorkday,
  todayInputValue,
} from '../../lib/format'
import { responseMessage } from '../../lib/errors'

const statusOptions = [
  { label: 'All records', value: 'ALL' },
  { label: 'Completed', value: 'COMPLETED' },
  { label: 'Working', value: 'WORKING' },
  { label: 'On break', value: 'ON_BREAK' },
  { label: 'Not started', value: 'NOT_STARTED' },
  { label: 'Absent', value: 'ABSENT' },
  { label: 'Leave', value: 'ON_LEAVE' },
  { label: 'Holiday', value: 'HOLIDAY' },
  { label: 'Weekly off', value: 'WEEKLY_OFF' },
  { label: 'Incomplete', value: 'INCOMPLETE' },
]

const stateCopy: Record<AttendanceState, string> = {
  NOT_STARTED: 'No session was started for this workday.',
  WORKING: 'This session is still open and being counted.',
  ON_BREAK: 'A break is currently in progress.',
  COMPLETED: 'This workday is complete.',
}

const correctionTypeLabels: Record<CorrectionRequestType, string> = {
  MISSING_CLOCK_IN: 'Missing sign-in',
  MISSING_CLOCK_OUT: 'Missing sign-out',
  INCORRECT_CLOCK_IN: 'Incorrect sign-in',
  INCORRECT_CLOCK_OUT: 'Incorrect sign-out',
  INCORRECT_BREAK_START: 'Incorrect break start',
  INCORRECT_BREAK_END: 'Incorrect break end',
  INCORRECT_ATTENDANCE_DATE: 'Incorrect attendance date',
}

const correctionTypes = Object.keys(correctionTypeLabels) as CorrectionRequestType[]

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

function toLocalInput(utc: string | null): string {
  if (!utc) return ''
  const date = new Date(`${utc}Z`)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function toUtcLocalDateTime(value: string): string | null {
  if (!value) return null
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return null
  return date.toISOString().slice(0, 19)
}

function monthBounds(month: string): { from: string; to: string } {
  const [year, monthNumber] = month.split('-').map(Number)
  const lastDay = new Date(year, monthNumber, 0).getDate()
  return { from: `${month}-01`, to: `${month}-${pad(lastDay)}` }
}

function currentMonth(): string {
  return todayInputValue().slice(0, 7)
}

interface CorrectionFormState {
  type: CorrectionRequestType
  reason: string
  requestedClockIn: string
  requestedClockOut: string
  requestedWorkday: string
  breakId: string
  requestedBreakStart: string
  requestedBreakEnd: string
}

export default function MyAttendance() {
  const { toast } = useToast()
  const queryClient = useQueryClient()
  const [view, setView] = useState<'day' | 'month'>('day')
  const [day, setDay] = useState(todayInputValue())
  const [month, setMonth] = useState(currentMonth())
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('ALL')
  const [selected, setSelected] = useState<AttendanceRecord | null>(null)
  const [correctionTarget, setCorrectionTarget] = useState<AttendanceRecord | null>(null)
  const [correctionForm, setCorrectionForm] = useState<CorrectionFormState | null>(null)
  const [formError, setFormError] = useState<string | null>(null)

  const bounds = view === 'day' ? { from: day, to: day } : monthBounds(month)
  const history = useQuery({
    queryKey: ['attendance', 'history', bounds.from, bounds.to],
    queryFn: () => getAttendanceHistory({ from: bounds.from, to: bounds.to, size: 100 }),
  })
  const corrections = useQuery({
    queryKey: ['attendance', 'corrections'],
    queryFn: listMyCorrections,
  })

  const submit = useMutation({
    mutationFn: async () => {
      if (!correctionTarget?.id || !correctionForm) {
        throw new Error('Choose an attendance session and a correction type.')
      }
      return submitCorrection(correctionTarget.id, {
        type: correctionForm.type,
        reason: correctionForm.reason,
        requestedClockInAtUtc: toUtcLocalDateTime(correctionForm.requestedClockIn),
        requestedClockOutAtUtc: toUtcLocalDateTime(correctionForm.requestedClockOut),
        requestedWorkday: correctionForm.requestedWorkday || null,
        breakId: correctionForm.breakId ? Number(correctionForm.breakId) : null,
        requestedBreakStartedAtUtc: toUtcLocalDateTime(correctionForm.requestedBreakStart),
        requestedBreakEndedAtUtc: toUtcLocalDateTime(correctionForm.requestedBreakEnd),
      })
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['attendance', 'corrections'] })
      setCorrectionTarget(null)
      setCorrectionForm(null)
      setFormError(null)
      toast({
        title: 'Correction requested',
        description: 'An administrator will review the request and record a reason.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      setFormError(responseMessage(error, 'The correction request could not be submitted.'))
    },
  })

  const cancel = useMutation({
    mutationFn: cancelCorrection,
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['attendance', 'corrections'] })
      toast({ title: 'Correction cancelled', tone: 'success' })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Could not cancel the request',
        description: responseMessage(error, 'Refresh the list and try again.'),
        tone: 'error',
      })
    },
  })

  const records = useMemo(() => history.data?.content ?? [], [history.data])
  const filtered = useMemo(() => {
    const needle = search.trim().toLowerCase()
    return records.filter((record) => {
      const matchesStatus =
        status === 'ALL' ||
        record.state === status ||
        record.dayResultStatus === status ||
        (status === 'INCOMPLETE' && record.incomplete === true)
      const matchesSearch =
        !needle ||
        `${record.workday} ${formatShortDate(record.workday)}`.toLowerCase().includes(needle)
      return matchesStatus && matchesSearch
    })
  }, [records, search, status])

  function openCorrection(record: AttendanceRecord) {
    const type: CorrectionRequestType = record.clockOutAtUtc ? 'INCORRECT_CLOCK_OUT' : 'MISSING_CLOCK_OUT'
    setCorrectionTarget(record)
    setFormError(null)
    setCorrectionForm({
      type,
      reason: '',
      requestedClockIn: toLocalInput(record.clockInAtUtc),
      requestedClockOut: toLocalInput(record.clockOutAtUtc),
      requestedWorkday: record.workday,
      breakId: record.breaks[0] ? String(record.breaks[0].id) : '',
      requestedBreakStart: record.breaks[0] ? toLocalInput(record.breaks[0].startedAtUtc) : '',
      requestedBreakEnd: record.breaks[0] ? toLocalInput(record.breaks[0].endedAtUtc) : '',
    })
  }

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
                description: 'Breaks are excluded from net work time. Corrections need admin approval.',
                tone: 'info',
              })
            }
            variant="secondary"
          >
            How records work
          </Button>
        }
        description="Day and month history with correction requests. Breaks are excluded from net work time."
        eyebrow="My time"
        meta={
          <>
            <StatusBadge status="ACTIVE" label={`${records.length} sessions`} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarRange aria-hidden="true" className="size-3.5 text-slate-400" />
              {formatShortDate(bounds.from)} – {formatShortDate(bounds.to)}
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
          description="Pick a single day or a whole month, then search or filter the records."
          icon={Clock3}
          title="Attendance records"
        />
        <CardBody className="space-y-4">
          <Tabs
            ariaLabel="Attendance history view"
            onChange={(id) => setView(id as 'day' | 'month')}
            tabs={[
              { id: 'day', label: 'Day' },
              { id: 'month', label: 'Month' },
            ]}
            value={view}
          />
          <TabPanel id="day">
            {view === 'day' && (
              <DateField
                id="attendance-day"
                label="Day"
                onChange={(event) => setDay(event.target.value)}
                value={day}
              />
            )}
          </TabPanel>
          <TabPanel id="month">
            {view === 'month' && (
              <div className="max-w-xs">
                <label className="mb-1.5 block text-[13px] font-medium text-slate-700" htmlFor="attendance-month">
                  Month
                </label>
                <input
                  className="min-h-10 w-full rounded-lg border border-slate-200 bg-white px-3 text-sm text-ink shadow-sm focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10"
                  id="attendance-month"
                  onChange={(event) => setMonth(event.target.value)}
                  type="month"
                  value={month}
                />
              </div>
            )}
          </TabPanel>

          <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_13rem]">
            <SearchInput
              label="Search attendance records"
              onValueChange={setSearch}
              placeholder="Search by workday"
              value={search}
            />
            <FilterDropdown label="Status" onChange={setStatus} options={statusOptions} value={status} />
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
                header: 'Sign in',
                cell: (record: AttendanceRecord) => (
                  <span className="whitespace-nowrap text-[13px] text-slate-600 tabular">
                    {formatTimestamp(record.clockInAtUtc, record.timezoneId)}
                  </span>
                ),
              },
              {
                id: 'out',
                header: 'Sign out',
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
                  <span
                    className={`whitespace-nowrap text-[13px] font-semibold tabular ${
                      record.metrics?.netWorkTone === 'RED' ? 'text-red-700' : 'text-emerald-700'
                    }`}
                  >
                    {formatDuration(record.workedSeconds)}
                  </span>
                ),
              },
              {
                id: 'break',
                header: 'Breaks',
                cell: (record: AttendanceRecord) => (
                  <span
                    className={`whitespace-nowrap text-[13px] tabular ${
                      record.metrics?.breakTone === 'RED' ? 'font-semibold text-red-700' : 'text-amber-700'
                    }`}
                  >
                    {formatDuration(record.breakSeconds)}
                  </span>
                ),
              },
              {
                id: 'late',
                header: 'Late',
                cell: (record: AttendanceRecord) =>
                  record.metrics?.late ? (
                    <span className="whitespace-nowrap text-[13px] font-semibold text-red-700">
                      {formatLateMinutes(record.metrics.lateMinutes)}
                    </span>
                  ) : (
                    <span className="text-[13px] text-slate-400">—</span>
                  ),
              },
              {
                id: 'state',
                header: 'State',
                cell: (record: AttendanceRecord) => (
                  <div className="flex flex-col items-start gap-1">
                    <StatusBadge status={record.state} />
                    {record.incomplete && <StatusBadge status="INCOMPLETE" />}
                    {record.dayResultStatus && record.dayResultStatus !== (record.state as string) && (
                      <StatusBadge status={record.dayResultStatus} />
                    )}
                    {record.metrics?.scheduleMissing && (
                      <span className="text-[11px] text-slate-500">No schedule assigned</span>
                    )}
                  </div>
                ),
              },
              {
                id: 'actions',
                header: <span className="sr-only">Actions</span>,
                className: 'text-right',
                headerClassName: 'text-right',
                cell: (record: AttendanceRecord) => (
                  <div className="flex justify-end gap-1">
                    <Button icon={Eye} onClick={() => setSelected(record)} size="sm" variant="ghost">
                      Details
                    </Button>
                    <Button
                      disabled={record.id == null}
                      icon={Plus}
                      onClick={() => openCorrection(record)}
                      size="sm"
                      variant="ghost"
                    >
                      Correct
                    </Button>
                  </div>
                ),
              },
            ]}
            data={filtered}
            emptyDescription={
              records.length === 0
                ? 'No attendance was recorded in this period.'
                : 'No record matches the current search and status filter.'
            }
            emptyIcon={CalendarDays}
            emptyTitle={records.length === 0 ? 'No attendance in this period' : 'No matching records'}
            getRowKey={(record) => record.id ?? record.workday}
            minWidthClassName="min-w-[980px]"
          />
        </CardBody>
      </Card>

      <Card className="mt-5">
        <CardHeader
          description="Requests are reviewed by an administrator. Pending requests can be cancelled."
          icon={FileClock}
          title="Correction requests"
        />
        <CardBody className="space-y-3">
          {corrections.isPending ? (
            <p className="py-4 text-center text-sm text-muted" role="status">
              Loading correction requests…
            </p>
          ) : corrections.isError ? (
            <ErrorState
              description="Correction requests could not be loaded."
              onRetry={() => void corrections.refetch()}
              title="Corrections unavailable"
            />
          ) : (corrections.data?.content.length ?? 0) === 0 ? (
            <p className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-sm text-muted">
              No correction requests yet. Use “Correct” on an attendance record to create one.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
              {corrections.data?.content.map((request: CorrectionRequest) => (
                <li className="flex flex-wrap items-start justify-between gap-3 px-4 py-3" key={request.id}>
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="text-[13px] font-semibold text-ink">
                        {correctionTypeLabels[request.type]}
                      </p>
                      <StatusBadge status={request.status} />
                      <span className="text-[11px] text-slate-500">
                        {formatWorkday(request.workday)}
                      </span>
                    </div>
                    <p className="mt-1 max-w-2xl text-[12px] leading-5 text-slate-600">
                      {request.reason}
                    </p>
                    {request.reviewerReason && (
                      <p className="mt-1 text-[11px] text-slate-500">
                        Reviewer: {request.reviewerReason}
                      </p>
                    )}
                  </div>
                  {request.status === 'PENDING' && (
                    <Button
                      disabled={cancel.isPending}
                      icon={XCircle}
                      onClick={() => cancel.mutate(request.id)}
                      size="sm"
                      variant="secondary"
                    >
                      Cancel
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          )}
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
                ['Sign in', formatTimestamp(selected.clockInAtUtc, selected.timezoneId)],
                ['Sign out', formatTimestamp(selected.clockOutAtUtc, selected.timezoneId)],
                ['Net work', formatDurationPrecise(selected.workedSeconds)],
                ['Break time', formatDurationPrecise(selected.breakSeconds)],
                ['Late', selected.metrics?.late ? formatLateMinutes(selected.metrics.lateMinutes) : 'On time'],
                ['Overtime', formatDuration(selected.metrics?.overtimeSeconds ?? 0)],
                ['Shortfall', formatDuration(selected.metrics?.shortfallSeconds ?? 0)],
                ['Required net', formatDuration(selected.metrics?.requiredNetSeconds ?? 0)],
                ['Day result', selected.dayResultStatus ?? '—'],
                [
                  'Shift',
                  selected.shiftStartTime && selected.shiftEndTime
                    ? `${formatScheduleTime(selected.shiftStartTime)} – ${formatScheduleTime(selected.shiftEndTime)}`
                    : selected.scheduleType ?? (selected.metrics?.scheduleMissing ? 'No schedule assigned' : 'No schedule'),
                ],
                ['Incomplete', selected.incomplete ? 'Yes' : 'No'],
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
                        Break {index + 1} · {formatTimestamp(item.startedAtUtc, selected.timezoneId)} –{' '}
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

            <div className="flex flex-wrap items-center justify-between gap-3">
              <p className="text-[11px] leading-5 text-slate-400">
                Times are shown in {selected.timezoneId}. Corrections are approved by an administrator.
              </p>
              <Button
                disabled={selected.id == null}
                icon={Plus}
                onClick={() => {
                  const record = selected
                  setSelected(null)
                  openCorrection(record)
                }}
                variant="secondary"
              >
                Request correction
              </Button>
            </div>
          </div>
        )}
      </Modal>

      <Modal
        description={
          correctionTarget
            ? `${formatWorkday(correctionTarget.workday)} · session #${correctionTarget.id}`
            : undefined
        }
        footer={
          <>
            <Button
              disabled={submit.isPending}
              onClick={() => {
                setCorrectionTarget(null)
                setCorrectionForm(null)
                setFormError(null)
              }}
              variant="secondary"
            >
              Close
            </Button>
            <Button
              isLoading={submit.isPending}
              onClick={() => {
                if (!correctionForm?.reason.trim()) {
                  setFormError('A reason is required.')
                  return
                }
                setFormError(null)
                submit.mutate()
              }}
              variant="primary"
            >
              Submit request
            </Button>
          </>
        }
        onClose={() => {
          setCorrectionTarget(null)
          setCorrectionForm(null)
          setFormError(null)
        }}
        open={correctionTarget !== null && correctionForm !== null}
        size="md"
        title="Request an attendance correction"
      >
        {correctionForm && correctionTarget && (
          <div className="space-y-4">
            <SelectField
              id="correction-type"
              label="Correction type"
              onChange={(event) =>
                setCorrectionForm({ ...correctionForm, type: event.target.value as CorrectionRequestType })
              }
              value={correctionForm.type}
            >
              {correctionTypes.map((type) => (
                <option key={type} value={type}>
                  {correctionTypeLabels[type]}
                </option>
              ))}
            </SelectField>

            {(correctionForm.type === 'MISSING_CLOCK_IN' ||
              correctionForm.type === 'INCORRECT_CLOCK_IN') && (
              <TextInput
                id="correction-clock-in"
                label="Requested sign-in"
                onChange={(event) =>
                  setCorrectionForm({ ...correctionForm, requestedClockIn: event.target.value })
                }
                type="datetime-local"
                value={correctionForm.requestedClockIn}
              />
            )}

            {(correctionForm.type === 'MISSING_CLOCK_OUT' ||
              correctionForm.type === 'INCORRECT_CLOCK_OUT') && (
              <TextInput
                id="correction-clock-out"
                label="Requested sign-out"
                onChange={(event) =>
                  setCorrectionForm({ ...correctionForm, requestedClockOut: event.target.value })
                }
                type="datetime-local"
                value={correctionForm.requestedClockOut}
              />
            )}

            {correctionForm.type === 'INCORRECT_ATTENDANCE_DATE' && (
              <DateField
                id="correction-workday"
                label="Requested attendance date"
                onChange={(event) =>
                  setCorrectionForm({ ...correctionForm, requestedWorkday: event.target.value })
                }
                value={correctionForm.requestedWorkday}
              />
            )}

            {(correctionForm.type === 'INCORRECT_BREAK_START' ||
              correctionForm.type === 'INCORRECT_BREAK_END') && (
              <>
                <SelectField
                  id="correction-break"
                  label="Break"
                  onChange={(event) =>
                    setCorrectionForm({ ...correctionForm, breakId: event.target.value })
                  }
                  value={correctionForm.breakId}
                >
                  <option value="">Choose a break</option>
                  {correctionTarget.breaks.map((item, index) => (
                    <option key={item.id} value={item.id}>
                      Break {index + 1} · {formatTimestamp(item.startedAtUtc, correctionTarget.timezoneId)}
                    </option>
                  ))}
                </SelectField>
                {correctionForm.type === 'INCORRECT_BREAK_START' ? (
                  <TextInput
                    id="correction-break-start"
                    label="Requested break start"
                    onChange={(event) =>
                      setCorrectionForm({ ...correctionForm, requestedBreakStart: event.target.value })
                    }
                    type="datetime-local"
                    value={correctionForm.requestedBreakStart}
                  />
                ) : (
                  <TextInput
                    id="correction-break-end"
                    label="Requested break end"
                    onChange={(event) =>
                      setCorrectionForm({ ...correctionForm, requestedBreakEnd: event.target.value })
                    }
                    type="datetime-local"
                    value={correctionForm.requestedBreakEnd}
                  />
                )}
              </>
            )}

            <TextareaField
              hint="Explain what happened. The administrator sees this reason."
              id="correction-reason"
              label="Reason"
              onChange={(event) =>
                setCorrectionForm({ ...correctionForm, reason: event.target.value })
              }
              required
              value={correctionForm.reason}
            />

            {formError && (
              <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
                {formError}
              </p>
            )}
          </div>
        )}
      </Modal>
    </div>
  )
}

function TextInput(props: {
  id: string
  label: string
  type: string
  value: string
  onChange: (event: ChangeEvent<HTMLInputElement>) => void
}) {
  return (
    <div>
      <label className="mb-1.5 block text-[13px] font-medium text-slate-700" htmlFor={props.id}>
        {props.label}
      </label>
      <input
        className="min-h-10 w-full rounded-lg border border-slate-200 bg-white px-3 text-sm text-ink shadow-sm focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10"
        id={props.id}
        onChange={props.onChange}
        type={props.type}
        value={props.value}
      />
    </div>
  )
}

