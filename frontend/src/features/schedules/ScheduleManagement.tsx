import {
  CalendarDays,
  CalendarRange,
  CheckSquare,
  Pencil,
  Plus,
  Users,
} from 'lucide-react'
import { useEffect, useState, type FormEvent } from 'react'
import {
  assignSchedule,
  closeScheduleAssignment,
  createSchedule,
  deleteSchedule,
  listScheduleAssignments,
  listSchedules,
  setScheduleActive,
  updateSchedule,
  type ScheduleAssignment,
  type ScheduleDefinition,
  type ScheduleRecord,
  type ScheduleType,
} from '../../api/schedules'
import {
  createHoliday,
  deleteHoliday,
  listHolidays,
  setHolidayActive,
  updateHoliday,
  type HolidayDefinition,
  type HolidayRecord,
} from '../../api/holidays'
import { listEmployees, type EmployeeRecord } from '../../api/employees'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { Calendar, type CalendarEvent } from '../../components/ui/Calendar'
import {
  CheckboxField,
  DateField,
  SelectField,
  TextInput,
  TimeField,
} from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, PageLoading } from '../../components/ui/States'
import { Tabs } from '../../components/ui/Tabs'
import { Modal } from '../../components/ui/Modal'
import { ConfirmationDialog } from '../../components/ui/Modal'
import { formatMonth, formatScheduleTime } from '../../lib/format'
import { responseMessage } from '../../lib/errors'

const WEEKDAYS = [
  { value: 1, label: 'Monday' },
  { value: 2, label: 'Tuesday' },
  { value: 3, label: 'Wednesday' },
  { value: 4, label: 'Thursday' },
  { value: 5, label: 'Friday' },
  { value: 6, label: 'Saturday' },
  { value: 7, label: 'Sunday' },
]

const scheduleTypeLabels: Record<ScheduleType, string> = {
  FIXED: 'Fixed shift',
  FLEXIBLE_DAILY: 'Flexible daily hours',
  FLEXIBLE_WEEKLY: 'Flexible weekly hours',
}

interface PageResult<T> {
  content: T[]
  totalPages: number
}

async function loadAllPages<T>(loadPage: (page: number) => Promise<PageResult<T>>): Promise<T[]> {
  const firstPage = await loadPage(0)
  if (firstPage.totalPages < 2) return firstPage.content
  const remainingPages = await Promise.all(
    Array.from({ length: firstPage.totalPages - 1 }, (_, index) => loadPage(index + 1)),
  )
  return firstPage.content.concat(...remainingPages.map((page) => page.content))
}

export default function ScheduleManagement({ onBack }: { onBack?: () => void } = {}) {
  void onBack
  const [activeTab, setActiveTab] = useState<'schedules' | 'holidays'>('schedules')
  const [calendarMonth, setCalendarMonth] = useState(() => {
    const now = new Date()
    return new Date(now.getFullYear(), now.getMonth(), 1)
  })
  const [schedules, setSchedules] = useState<ScheduleRecord[]>([])
  const [holidays, setHolidays] = useState<HolidayRecord[]>([])
  const [employees, setEmployees] = useState<EmployeeRecord[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [editingSchedule, setEditingSchedule] = useState<ScheduleRecord | null>(null)
  const [creatingSchedule, setCreatingSchedule] = useState(false)
  const [editingHoliday, setEditingHoliday] = useState<HolidayRecord | null>(null)
  const [creatingHoliday, setCreatingHoliday] = useState(false)
  const [selectedScheduleId, setSelectedScheduleId] = useState<number | null>(null)
  const [assignments, setAssignments] = useState<ScheduleAssignment[]>([])
  const [assignmentError, setAssignmentError] = useState<string | null>(null)
  const [assignmentEmployeeId, setAssignmentEmployeeId] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState('')
  const [effectiveTo, setEffectiveTo] = useState('')
  const [endDates, setEndDates] = useState<Record<number, string>>({})
  const [saving, setSaving] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<
    { kind: 'schedule' | 'holiday'; id: number; name: string } | null
  >(null)
  const [deleting, setDeleting] = useState(false)

  async function fetchManagementData() {
    return Promise.all([
      loadAllPages((page) => listSchedules(page)),
      loadAllPages((page) => listHolidays(page)),
      loadAllPages((page) => listEmployees({ page, size: 100, active: true })),
    ])
  }

  async function loadData() {
    setLoading(true)
    setError(null)
    try {
      const [nextSchedules, nextHolidays, nextEmployees] = await fetchManagementData()
      setSchedules(nextSchedules)
      setHolidays(nextHolidays)
      setEmployees(nextEmployees)
    } catch (loadError) {
      setError(responseMessage(loadError, 'Schedules and holidays could not be loaded.'))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    let active = true
    fetchManagementData()
      .then(([nextSchedules, nextHolidays, nextEmployees]) => {
        if (active) {
          setSchedules(nextSchedules)
          setHolidays(nextHolidays)
          setEmployees(nextEmployees)
        }
      })
      .catch((loadError: unknown) => {
        if (active) {
          setError(responseMessage(loadError, 'Schedules and holidays could not be loaded.'))
        }
      })
      .finally(() => {
        if (active) setLoading(false)
      })

    return () => {
      active = false
    }
  }, [])

  async function openAssignments(scheduleId: number) {
    setSelectedScheduleId(scheduleId)
    setAssignments([])
    setAssignmentError(null)
    try {
      setAssignments(await listScheduleAssignments(scheduleId))
    } catch {
      setAssignmentError('Schedule assignments could not be loaded.')
    }
  }

  async function saveScheduleDefinition(request: ScheduleDefinition) {
    setSaving(true)
    setError(null)
    try {
      if (editingSchedule) {
        await updateSchedule(editingSchedule.id, request)
        setNotice('Schedule updated.')
      } else {
        await createSchedule(request)
        setNotice('Schedule created.')
      }
      setEditingSchedule(null)
      setCreatingSchedule(false)
      await loadData()
    } catch (saveError) {
      setError(responseMessage(saveError, 'Schedule could not be saved.'))
    } finally {
      setSaving(false)
    }
  }

  async function toggleSchedule(schedule: ScheduleRecord) {
    setError(null)
    try {
      await setScheduleActive(schedule.id, !schedule.active)
      setNotice(schedule.active ? 'Schedule deactivated.' : 'Schedule activated.')
      await loadData()
    } catch (saveError) {
      setError(responseMessage(saveError, 'Schedule status could not be changed.'))
    }
  }

  async function submitAssignment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (selectedScheduleId === null) return
    setSaving(true)
    setAssignmentError(null)
    try {
      await assignSchedule(selectedScheduleId, {
        employeeId: Number(assignmentEmployeeId),
        effectiveFrom,
        effectiveTo: effectiveTo || null,
      })
      setNotice('Schedule assigned. Effective dates are inclusive.')
      setAssignmentEmployeeId('')
      setEffectiveFrom('')
      setEffectiveTo('')
      await openAssignments(selectedScheduleId)
    } catch (saveError) {
      setAssignmentError(responseMessage(saveError, 'Schedule assignment could not be saved.'))
    } finally {
      setSaving(false)
    }
  }

  async function submitEndDate(event: FormEvent<HTMLFormElement>, assignmentId: number) {
    event.preventDefault()
    const effectiveEndDate = endDates[assignmentId]
    if (!effectiveEndDate || selectedScheduleId === null) return
    setSaving(true)
    setAssignmentError(null)
    try {
      await closeScheduleAssignment(assignmentId, effectiveEndDate)
      setNotice('Schedule assignment end date saved.')
      setEndDates((current) => ({ ...current, [assignmentId]: '' }))
      await openAssignments(selectedScheduleId)
    } catch (saveError) {
      setAssignmentError(responseMessage(saveError, 'Schedule assignment could not be closed.'))
    } finally {
      setSaving(false)
    }
  }

  async function saveHolidayDefinition(request: HolidayDefinition) {
    setSaving(true)
    setError(null)
    try {
      if (editingHoliday) {
        await updateHoliday(editingHoliday.id, request)
        setNotice('Holiday updated.')
      } else {
        await createHoliday(request)
        setNotice('Holiday created.')
      }
      setEditingHoliday(null)
      setCreatingHoliday(false)
      await loadData()
    } catch (saveError) {
      setError(responseMessage(saveError, 'Holiday could not be saved.'))
    } finally {
      setSaving(false)
    }
  }

  async function toggleHoliday(holiday: HolidayRecord) {
    setError(null)
    try {
      await setHolidayActive(holiday.id, !holiday.active)
      setNotice(holiday.active ? 'Holiday deactivated.' : 'Holiday activated.')
      await loadData()
    } catch (saveError) {
      setError(responseMessage(saveError, 'Holiday status could not be changed.'))
    }
  }

  async function confirmDelete() {
    if (!deleteTarget) return
    setDeleting(true)
    setError(null)
    try {
      if (deleteTarget.kind === 'schedule') {
        await deleteSchedule(deleteTarget.id)
        setNotice(`Schedule “${deleteTarget.name}” deleted.`)
      } else {
        await deleteHoliday(deleteTarget.id)
        setNotice(`Holiday “${deleteTarget.name}” deleted.`)
      }
      setDeleteTarget(null)
      await loadData()
    } catch (deleteError) {
      setError(responseMessage(deleteError, 'The item could not be deleted.'))
    } finally {
      setDeleting(false)
    }
  }

  function startScheduleEdit(schedule: ScheduleRecord) {
    setCreatingSchedule(false)
    setEditingSchedule(schedule)
    setError(null)
  }

  function startHolidayEdit(holiday: HolidayRecord) {
    setCreatingHoliday(false)
    setEditingHoliday(holiday)
    setError(null)
  }

  const selectedSchedule = schedules.find((schedule) => schedule.id === selectedScheduleId)
  const activeSchedules = schedules.filter((schedule) => schedule.active).length
  const upcomingHolidays = holidays.filter((holiday) => holiday.active).length
  const calendarEvents: CalendarEvent[] = holidays
    .filter((holiday) => holiday.active)
    .map((holiday) => ({
      id: holiday.id,
      date: holiday.holidayDate,
      label: holiday.name,
      tone: holiday.appliesGlobally ? 'brand' : 'warning',
    }))

  return (
    <div>
      <PageHeader
        description="Configure effective-dated work schedules and the company holiday calendar."
        eyebrow="Workforce planning"
        meta={
          <>
            <StatusBadge
              status="ACTIVE"
              label={`${activeSchedules} active ${activeSchedules === 1 ? 'schedule' : 'schedules'}`}
            />
            <StatusBadge
              status="SCHEDULED"
              label={`${upcomingHolidays} active ${upcomingHolidays === 1 ? 'holiday' : 'holidays'}`}
            />
          </>
        }
        title="Schedules and holidays"
      />

      {notice && (
        <p
          className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] font-medium leading-5 text-emerald-800"
          role="status"
        >
          <CheckSquare aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {notice}
        </p>
      )}
      {error && (
        <div
          className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3"
          role="alert"
        >
          <p className="text-[13px] font-medium text-red-800">{error}</p>
          <Button onClick={() => void loadData()} size="sm" variant="secondary">
            Retry
          </Button>
        </div>
      )}

      <Tabs
        ariaLabel="Calendar management"
        className="mb-5"
        onChange={(id) => {
          setActiveTab(id as 'schedules' | 'holidays')
          setError(null)
          setNotice(null)
        }}
        tabs={[
          { id: 'schedules', label: 'Schedules' },
          { id: 'holidays', label: 'Holidays' },
        ]}
        value={activeTab}
      />

      {loading ? (
        <PageLoading label="Loading schedules and holidays…" />
      ) : activeTab === 'schedules' ? (
        <div aria-label="Schedules" id="tabpanel-schedules" role="tabpanel">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <p className="text-[13px] text-slate-500">
              {schedules.length} schedule{schedules.length === 1 ? '' : 's'} configured
            </p>
            <Button
              icon={Plus}
              onClick={() => {
                setCreatingSchedule(true)
                setError(null)
              }}
              variant="primary"
            >
              Add schedule
            </Button>
          </div>
          {schedules.length === 0 ? (
            <Card>
              <EmptyState
                description="Create a fixed or flexible schedule, then assign it to active employees."
                icon={CalendarDays}
                title="No schedules yet"
              />
            </Card>
          ) : (
            <div className="grid gap-4 lg:grid-cols-2">
              {schedules.map((schedule) => (
                <Card key={schedule.id}>
                  <CardHeader
                    action={
                      <StatusBadge status={schedule.active ? 'ACTIVE' : 'INACTIVE'} />
                    }
                    description={scheduleTypeLabels[schedule.scheduleType]}
                    icon={CalendarDays}
                    title={schedule.name}
                  />
                  <CardBody className="space-y-4">
                    <dl className="grid grid-cols-2 gap-3">
                      {[
                        ['Working days', formatDays(schedule.workingDays)],
                        ['Hours', formatScheduleHours(schedule)],
                        ['Allowed window', formatWindow(schedule.allowedStartTime, schedule.allowedEndTime)],
                        [
                          'Grace period',
                          schedule.gracePeriodMinutes === null
                            ? 'Not configured'
                            : `${schedule.gracePeriodMinutes} minutes`,
                        ],
                      ].map(([label, value]) => (
                        <div className="rounded-xl border border-slate-100 bg-slate-50/70 p-3" key={label}>
                          <dt className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                            {label}
                          </dt>
                          <dd className="mt-1 text-[13px] font-medium text-slate-700">{value}</dd>
                        </div>
                      ))}
                    </dl>
                    <div className="flex flex-wrap gap-2">
                      <Button icon={Pencil} onClick={() => startScheduleEdit(schedule)} size="sm">
                        Edit
                      </Button>
                      <Button
                        icon={Users}
                        onClick={() => void openAssignments(schedule.id)}
                        size="sm"
                        variant="primary"
                      >
                        Assignments
                      </Button>
                      <Button
                        onClick={() => void toggleSchedule(schedule)}
                        size="sm"
                        variant="ghost"
                      >
                        {schedule.active ? 'Deactivate' : 'Activate'}
                      </Button>
                      <Button
                        onClick={() =>
                          setDeleteTarget({ kind: 'schedule', id: schedule.id, name: schedule.name })
                        }
                        size="sm"
                        variant="ghost"
                      >
                        Delete
                      </Button>
                    </div>
                  </CardBody>
                </Card>
              ))}
            </div>
          )}
        </div>
      ) : (
        <div aria-label="Holidays" id="tabpanel-holidays" role="tabpanel">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
            <p className="text-[13px] text-slate-500">
              {holidays.length} holiday{holidays.length === 1 ? '' : 's'} recorded
            </p>
            <Button
              icon={Plus}
              onClick={() => {
                setCreatingHoliday(true)
                setError(null)
              }}
              variant="primary"
            >
              Add holiday
            </Button>
          </div>
          <div className="mb-5 grid gap-4 lg:grid-cols-[minmax(0,1.35fr)_minmax(0,0.65fr)]">
            <Calendar
              ariaLabel={`Holiday calendar for ${formatMonth(calendarMonth)}`}
              events={calendarEvents}
              month={calendarMonth}
              onMonthChange={setCalendarMonth}
            />
            <Card>
              <CardHeader
                description="Active holidays on the calendar."
                icon={CalendarRange}
                title="Holiday summary"
              />
              <CardBody className="space-y-3">
                <div className="rounded-xl border border-brand-100 bg-brand-50/60 p-4">
                  <p className="text-[11px] font-semibold uppercase tracking-[0.08em] text-brand-700">
                    Active holidays
                  </p>
                  <p className="mt-1 text-2xl font-semibold text-ink tabular">{upcomingHolidays}</p>
                  <p className="mt-1 text-xs text-slate-500">
                    Global holidays apply to every employee. Scoped holidays appear in amber.
                  </p>
                </div>
                <p className="text-xs leading-5 text-slate-500">
                  Deactivate a holiday to hide it from the calendar. Historical records keep their
                  original dates.
                </p>
              </CardBody>
            </Card>
          </div>

          {holidays.length > 0 ? (
            <Card>
              <CardHeader
                description="Every holiday with its scope and status."
                icon={CalendarDays}
                title="Holiday records"
              />
              <CardBody className="p-0">
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[720px] text-left">
                    <caption className="sr-only">Holiday records</caption>
                    <thead className="bg-slate-50/80">
                      <tr>
                        {['Date', 'Holiday', 'Type', 'Applies to', 'Status', 'Actions'].map(
                          (heading) => (
                            <th
                              className="whitespace-nowrap border-b border-slate-200 px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.06em] text-slate-500"
                              key={heading}
                              scope="col"
                            >
                              {heading}
                            </th>
                          ),
                        )}
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {holidays.map((holiday) => (
                        <tr className="transition-colors hover:bg-slate-50/70" key={holiday.id}>
                          <td className="whitespace-nowrap px-4 py-3 text-[13px] font-medium text-slate-700 tabular">
                            {holiday.holidayDate}
                          </td>
                          <td className="px-4 py-3 text-[13px] font-semibold text-ink">
                            {holiday.name}
                          </td>
                          <td className="px-4 py-3 text-[13px] text-slate-600">
                            {holiday.holidayType}
                          </td>
                          <td className="max-w-52 px-4 py-3 text-[13px] text-slate-600">
                            {holiday.appliesGlobally
                              ? 'Everyone'
                              : holiday.employees
                                  .map((employee) => employee.employeeCode)
                                  .join(', ')}
                          </td>
                          <td className="px-4 py-3">
                            <StatusBadge status={holiday.active ? 'ACTIVE' : 'INACTIVE'} />
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex gap-2">
                              <Button onClick={() => startHolidayEdit(holiday)} size="sm">
                                Edit
                              </Button>
                              <Button
                                onClick={() => void toggleHoliday(holiday)}
                                size="sm"
                                variant="ghost"
                              >
                                {holiday.active ? 'Deactivate' : 'Activate'}
                              </Button>
                              <Button
                                onClick={() =>
                                  setDeleteTarget({ kind: 'holiday', id: holiday.id, name: holiday.name })
                                }
                                size="sm"
                                variant="ghost"
                              >
                                Delete
                              </Button>
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </CardBody>
            </Card>
          ) : (
            <Card>
              <EmptyState
                description="Add the first company holiday to begin the calendar."
                icon={CalendarRange}
                title="No holidays yet"
              />
            </Card>
          )}
        </div>
      )}

      <Modal
        description="Fixed shifts track exact start and end times. Flexible schedules track required duration."
        onClose={() => {
          setCreatingSchedule(false)
          setEditingSchedule(null)
        }}
        open={creatingSchedule || editingSchedule !== null}
        size="lg"
        title={editingSchedule ? 'Edit schedule' : 'Create schedule'}
      >
        {(creatingSchedule || editingSchedule) && (
          <ScheduleEditor
            initial={editingSchedule}
            key={editingSchedule?.id ?? 'new'}
            onCancel={() => {
              setCreatingSchedule(false)
              setEditingSchedule(null)
            }}
            onSave={saveScheduleDefinition}
            saving={saving}
          />
        )}
      </Modal>

      <Modal
        description={
          selectedSchedule
            ? `${selectedSchedule.name} · assignment date ranges are inclusive.`
            : undefined
        }
        onClose={() => {
          setSelectedScheduleId(null)
          setAssignments([])
          setAssignmentError(null)
        }}
        open={selectedScheduleId !== null}
        size="lg"
        title="Employee assignments"
      >
        {selectedSchedule && (
          <div className="space-y-5">
            <form className="grid gap-4 sm:grid-cols-2" onSubmit={(event) => void submitAssignment(event)}>
              <SelectField
                id="assignment-employee"
                label="Employee"
                onChange={(event) => setAssignmentEmployeeId(event.target.value)}
                required
                value={assignmentEmployeeId}
              >
                <option value="">Choose employee</option>
                {employees.map((employee) => (
                  <option key={employee.id} value={employee.id}>
                    {employee.employeeCode} — {employee.firstName} {employee.lastName}
                  </option>
                ))}
              </SelectField>
              <DateField
                id="assignment-effective-from"
                label="Effective from"
                onChange={(event) => setEffectiveFrom(event.target.value)}
                required
                value={effectiveFrom}
              />
              <DateField
                id="assignment-effective-to"
                label="Effective to (inclusive, optional)"
                min={effectiveFrom || undefined}
                onChange={(event) => setEffectiveTo(event.target.value)}
                value={effectiveTo}
              />
              <div className="flex items-end">
                <Button
                  className="w-full"
                  disabled={saving || !selectedSchedule.active || employees.length === 0}
                  isLoading={saving}
                  type="submit"
                  variant="primary"
                >
                  Assign schedule
                </Button>
              </div>
              {employees.length === 0 && (
                <p className="text-xs text-slate-500 sm:col-span-2">
                  No active employees are available to assign.
                </p>
              )}
            </form>

            {assignmentError && (
              <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-[13px] text-red-800" role="alert">
                {assignmentError}
              </p>
            )}

            <section aria-label="Current assignments">
              <h3 className="text-[13px] font-semibold text-ink">Current assignments</h3>
              {assignments.length === 0 ? (
                <p className="mt-2 rounded-xl border border-dashed border-slate-200 px-4 py-6 text-center text-[13px] text-muted">
                  No assignments for this schedule.
                </p>
              ) : (
                <ul className="mt-2 divide-y divide-slate-100 rounded-xl border border-slate-200">
                  {assignments.map((assignment) => (
                    <li className="px-4 py-3" key={assignment.id}>
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="text-[13px] font-medium text-ink">
                          {assignment.employeeCode} — {assignment.employeeName}
                        </span>
                        <span className="text-xs text-slate-500 tabular">
                          {assignment.effectiveFrom} to {assignment.effectiveTo ?? 'Open-ended'}
                        </span>
                      </div>
                      {assignment.effectiveTo === null && (
                        <form
                          className="mt-2 flex flex-wrap items-end gap-2"
                          onSubmit={(event) => void submitEndDate(event, assignment.id)}
                        >
                          <DateField
                            className="min-h-9"
                            containerClassName="w-52"
                            id={`assignment-end-${assignment.id}`}
                            label="End date (inclusive)"
                            min={assignment.effectiveFrom}
                            onChange={(event) =>
                              setEndDates((current) => ({
                                ...current,
                                [assignment.id]: event.target.value,
                              }))
                            }
                            required
                            value={endDates[assignment.id] ?? ''}
                          />
                          <Button disabled={saving} size="sm" type="submit" variant="secondary">
                            Set end date
                          </Button>
                        </form>
                      )}
                    </li>
                  ))}
                </ul>
              )}
            </section>
          </div>
        )}
      </Modal>

      <Modal
        description="Global holidays apply to everyone. Scoped holidays apply only to selected employees."
        onClose={() => {
          setCreatingHoliday(false)
          setEditingHoliday(null)
        }}
        open={creatingHoliday || editingHoliday !== null}
        size="lg"
        title={editingHoliday ? 'Edit holiday' : 'Add holiday'}
      >
        {(creatingHoliday || editingHoliday) && (
          <HolidayEditor
            employees={employees}
            initial={editingHoliday}
            key={editingHoliday?.id ?? 'new'}
            onCancel={() => {
              setCreatingHoliday(false)
              setEditingHoliday(null)
            }}
            onSave={saveHolidayDefinition}
            saving={saving}
          />
        )}
      </Modal>
      <ConfirmationDialog
        confirmLabel="Delete"
        description={
          deleteTarget
            ? `“${deleteTarget.name}” will be deactivated (soft delete) and disappear from pickers. Past records keep their meaning.`
            : undefined
        }
        isLoading={deleting}
        onClose={() => setDeleteTarget(null)}
        onConfirm={() => void confirmDelete()}
        open={deleteTarget !== null}
        title={`Delete ${deleteTarget?.kind ?? 'item'}?`}
      />
    </div>
  )
}

function ScheduleEditor({
  initial,
  saving,
  onCancel,
  onSave,
}: {
  initial: ScheduleRecord | null
  saving: boolean
  onCancel: () => void
  onSave: (request: ScheduleDefinition) => Promise<void>
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [scheduleType, setScheduleType] = useState<ScheduleType>(initial?.scheduleType ?? 'FIXED')
  const [fixedStartTime, setFixedStartTime] = useState(initial?.fixedStartTime ?? '')
  const [fixedEndTime, setFixedEndTime] = useState(initial?.fixedEndTime ?? '')
  const [requiredMinutes, setRequiredMinutes] = useState(initial?.requiredMinutes?.toString() ?? '')
  const [allowedStartTime, setAllowedStartTime] = useState(initial?.allowedStartTime ?? '')
  const [allowedEndTime, setAllowedEndTime] = useState(initial?.allowedEndTime ?? '')
  const [gracePeriodMinutes, setGracePeriodMinutes] = useState(
    initial?.gracePeriodMinutes?.toString() ?? '',
  )
  const [breakAllowanceMinutes, setBreakAllowanceMinutes] = useState(
    initial?.breakAllowanceMinutes?.toString() ?? '',
  )
  const [workingDays, setWorkingDays] = useState<number[]>(initial?.workingDays ?? [1, 2, 3, 4, 5])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    await onSave({
      name: name.trim(),
      scheduleType,
      fixedStartTime: scheduleType === 'FIXED' ? fixedStartTime || null : null,
      fixedEndTime: scheduleType === 'FIXED' ? fixedEndTime || null : null,
      requiredMinutes: scheduleType === 'FIXED' ? null : Number(requiredMinutes),
      allowedStartTime: allowedStartTime || null,
      allowedEndTime: allowedEndTime || null,
      gracePeriodMinutes: gracePeriodMinutes === '' ? null : Number(gracePeriodMinutes),
      breakAllowanceMinutes: breakAllowanceMinutes === '' ? null : Number(breakAllowanceMinutes),
      workingDays: [...workingDays].sort((a, b) => a - b),
    })
  }

  function toggleDay(day: number) {
    setWorkingDays((current) =>
      current.includes(day) ? current.filter((value) => value !== day) : [...current, day],
    )
  }

  return (
    <form className="space-y-5" onSubmit={(event) => void submit(event)}>
      {initial && (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-xs leading-5 text-amber-800">
          A schedule with assignment history should not be changed. Create a new schedule to
          preserve the meaning of prior assignments.
        </p>
      )}
      <div className="grid gap-4 sm:grid-cols-2">
        <TextInput
          data-autofocus
          id="schedule-name"
          label="Schedule name"
          maxLength={120}
          onChange={(event) => setName(event.target.value)}
          required
          value={name}
        />
        <SelectField
          id="schedule-type"
          label="Schedule type"
          onChange={(event) => setScheduleType(event.target.value as ScheduleType)}
          value={scheduleType}
        >
          {(Object.keys(scheduleTypeLabels) as ScheduleType[]).map((type) => (
            <option key={type} value={type}>
              {scheduleTypeLabels[type]}
            </option>
          ))}
        </SelectField>
        {scheduleType === 'FIXED' ? (
          <>
            <TimeField
              id="schedule-start"
              label="Shift start"
              onChange={(event) => setFixedStartTime(event.target.value)}
              required
              value={fixedStartTime}
            />
            <TimeField
              id="schedule-end"
              label="Shift end"
              onChange={(event) => setFixedEndTime(event.target.value)}
              required
              value={fixedEndTime}
            />
          </>
        ) : (
          <TextInput
            containerClassName="sm:col-span-2"
            hint={
              scheduleType === 'FLEXIBLE_WEEKLY'
                ? 'Total required minutes across the working week.'
                : 'Required minutes for every working day.'
            }
            id="schedule-required-minutes"
            label={
              scheduleType === 'FLEXIBLE_WEEKLY'
                ? 'Required minutes per week'
                : 'Required minutes per working day'
            }
            min={1}
            onChange={(event) => setRequiredMinutes(event.target.value)}
            required
            type="number"
            value={requiredMinutes}
          />
        )}
        <TimeField
          id="schedule-allowed-start"
          label="Allowed start time (optional)"
          onChange={(event) => setAllowedStartTime(event.target.value)}
          value={allowedStartTime}
        />
        <TimeField
          id="schedule-allowed-end"
          label="Allowed end time (optional)"
          onChange={(event) => setAllowedEndTime(event.target.value)}
          value={allowedEndTime}
        />
        {scheduleType === 'FIXED' && (
          <TextInput
            containerClassName="sm:col-span-2"
            hint={
              gracePeriodMinutes === ''
                ? 'Warning: no grace period is set, so lateness is measured from the shift start. Set a value if the company allows a grace period.'
                : 'Minutes after the scheduled start before lateness is recorded.'
            }
            id="schedule-grace"
            label="Grace period in minutes (optional)"
            min={0}
            onChange={(event) => setGracePeriodMinutes(event.target.value)}
            type="number"
            value={gracePeriodMinutes}
          />
        )}
        <TextInput
          containerClassName="sm:col-span-2"
          hint="Daily break allowance. Defaults to 60 minutes when unset."
          id="schedule-break-allowance"
          label="Break allowance in minutes (optional)"
          min={0}
          onChange={(event) => setBreakAllowanceMinutes(event.target.value)}
          type="number"
          value={breakAllowanceMinutes}
        />
      </div>

      <fieldset>
        <legend className="text-[13px] font-medium text-slate-700">
          Working days (ISO: Monday through Sunday)
        </legend>
        <div className="mt-2 flex flex-wrap gap-2">
          {WEEKDAYS.map((day) => (
            <label
              className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-[13px] font-medium text-slate-600 transition has-[:checked]:border-brand-300 has-[:checked]:bg-brand-50 has-[:checked]:text-brand-800"
              key={day.value}
            >
              <input
                checked={workingDays.includes(day.value)}
                className="size-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1"
                onChange={() => toggleDay(day.value)}
                type="checkbox"
              />
              {day.label}
            </label>
          ))}
        </div>
      </fieldset>

      <div className="flex flex-wrap justify-end gap-2 border-t border-slate-100 pt-5">
        <Button disabled={saving} onClick={onCancel} variant="secondary">
          Cancel
        </Button>
        <Button isLoading={saving} type="submit" variant="primary">
          {initial ? 'Save changes' : 'Create schedule'}
        </Button>
      </div>
    </form>
  )
}

function HolidayEditor({
  employees,
  initial,
  saving,
  onCancel,
  onSave,
}: {
  employees: EmployeeRecord[]
  initial: HolidayRecord | null
  saving: boolean
  onCancel: () => void
  onSave: (request: HolidayDefinition) => Promise<void>
}) {
  const [holidayDate, setHolidayDate] = useState(initial?.holidayDate ?? '')
  const [name, setName] = useState(initial?.name ?? '')
  const [holidayType, setHolidayType] = useState(initial?.holidayType ?? '')
  const [appliesGlobally, setAppliesGlobally] = useState(initial?.appliesGlobally ?? true)
  const [employeeIds, setEmployeeIds] = useState<number[]>(
    initial?.employees.map((employee) => employee.id) ?? [],
  )
  const [scopeError, setScopeError] = useState<string | null>(null)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!appliesGlobally && employeeIds.length === 0) {
      setScopeError('Choose at least one employee for a scoped holiday.')
      return
    }
    setScopeError(null)
    await onSave({
      holidayDate,
      name: name.trim(),
      holidayType: holidayType.trim(),
      appliesGlobally,
      employeeIds: appliesGlobally ? [] : employeeIds,
    })
  }

  function toggleEmployee(employeeId: number) {
    setEmployeeIds((current) =>
      current.includes(employeeId)
        ? current.filter((id) => id !== employeeId)
        : [...current, employeeId],
    )
  }

  return (
    <form className="space-y-5" onSubmit={(event) => void submit(event)}>
      <div className="grid gap-4 sm:grid-cols-2">
        <DateField
          data-autofocus
          id="holiday-date"
          label="Holiday date"
          onChange={(event) => setHolidayDate(event.target.value)}
          required
          value={holidayDate}
        />
        <TextInput
          id="holiday-name"
          label="Holiday name"
          maxLength={160}
          onChange={(event) => setName(event.target.value)}
          required
          value={name}
        />
        <TextInput
          containerClassName="sm:col-span-2"
          id="holiday-type"
          label="Holiday type"
          maxLength={40}
          onChange={(event) => setHolidayType(event.target.value)}
          placeholder="Company, Regional, Public…"
          required
          value={holidayType}
        />
      </div>

      <CheckboxField
        checked={appliesGlobally}
        description="Global holidays appear for every employee on the calendar."
        id="holiday-global"
        label="Applies to all employees"
        onChange={(event) => {
          setAppliesGlobally(event.target.checked)
          setScopeError(null)
        }}
      />

      {!appliesGlobally && (
        <fieldset className="rounded-xl border border-slate-200 p-4">
          <legend className="px-1 text-[13px] font-medium text-slate-700">Select employees</legend>
          {employees.length === 0 ? (
            <p className="text-[13px] text-muted">No active employees are available.</p>
          ) : (
            <div className="grid gap-2 sm:grid-cols-2">
              {employees.map((employee) => (
                <label
                  className="inline-flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 text-[13px] text-slate-600 transition hover:bg-slate-50"
                  key={employee.id}
                >
                  <input
                    checked={employeeIds.includes(employee.id)}
                    className="size-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1"
                    onChange={() => toggleEmployee(employee.id)}
                    type="checkbox"
                  />
                  {employee.employeeCode} — {employee.firstName} {employee.lastName}
                </label>
              ))}
            </div>
          )}
        </fieldset>
      )}

      {scopeError && (
        <p className="text-[13px] font-medium text-red-700" role="alert">
          {scopeError}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-2 border-t border-slate-100 pt-5">
        <Button disabled={saving} onClick={onCancel} variant="secondary">
          Cancel
        </Button>
        <Button isLoading={saving} type="submit" variant="primary">
          {initial ? 'Save changes' : 'Create holiday'}
        </Button>
      </div>
    </form>
  )
}

function formatDays(days: number[]): string {
  return days
    .map((day) => WEEKDAYS.find((weekday) => weekday.value === day)?.label ?? String(day))
    .join(', ')
}

function formatScheduleHours(schedule: ScheduleRecord): string {
  if (schedule.scheduleType === 'FIXED') {
    return `${formatScheduleTime(schedule.fixedStartTime)} – ${formatScheduleTime(schedule.fixedEndTime)}`
  }
  return `${schedule.requiredMinutes ?? '—'} min ${schedule.scheduleType === 'FLEXIBLE_WEEKLY' ? 'per week' : 'per working day'}`
}

function formatWindow(start: string | null, end: string | null): string {
  return start && end
    ? `${formatScheduleTime(start)} – ${formatScheduleTime(end)}`
    : 'No window'
}
