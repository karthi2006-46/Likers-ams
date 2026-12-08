import { useEffect, useState, type FormEvent } from 'react'
import {
  assignSchedule,
  closeScheduleAssignment,
  createSchedule,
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
  listHolidays,
  setHolidayActive,
  updateHoliday,
  type HolidayDefinition,
  type HolidayRecord,
} from '../../api/holidays'
import { listEmployees, type EmployeeRecord } from '../../api/employees'

const WEEKDAYS = [
  { value: 1, label: 'Monday' },
  { value: 2, label: 'Tuesday' },
  { value: 3, label: 'Wednesday' },
  { value: 4, label: 'Thursday' },
  { value: 5, label: 'Friday' },
  { value: 6, label: 'Saturday' },
  { value: 7, label: 'Sunday' },
]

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

function errorMessage(error: unknown, fallback: string): string {
  if (
    typeof error === 'object'
    && error !== null
    && 'response' in error
    && typeof error.response === 'object'
    && error.response !== null
    && 'data' in error.response
    && typeof error.response.data === 'object'
    && error.response.data !== null
    && 'message' in error.response.data
    && typeof error.response.data.message === 'string'
  ) {
    return error.response.data.message
  }
  return fallback
}

function ScheduleManagement({ onBack }: { onBack: () => void }) {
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
  const [assignmentEmployeeId, setAssignmentEmployeeId] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState('')
  const [effectiveTo, setEffectiveTo] = useState('')
  const [endDates, setEndDates] = useState<Record<number, string>>({})
  const [saving, setSaving] = useState(false)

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
      setError(errorMessage(loadError, 'Schedules and holidays could not be loaded.'))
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
        if (active) setError(errorMessage(loadError, 'Schedules and holidays could not be loaded.'))
      })
      .finally(() => {
        if (active) setLoading(false)
      })

    return () => {
      active = false
    }
  }, [])

  function retryLoad() {
    void loadData()
  }

  async function openAssignments(scheduleId: number) {
    setSelectedScheduleId(scheduleId)
    setAssignments([])
    setError(null)
    try {
      setAssignments(await listScheduleAssignments(scheduleId))
    } catch (loadError) {
      setError(errorMessage(loadError, 'Schedule assignments could not be loaded.'))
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
      setError(errorMessage(saveError, 'Schedule could not be saved.'))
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
      setError(errorMessage(saveError, 'Schedule status could not be changed.'))
    }
  }

  async function submitAssignment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (selectedScheduleId === null) return
    setSaving(true)
    setError(null)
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
      setError(errorMessage(saveError, 'Schedule assignment could not be saved.'))
    } finally {
      setSaving(false)
    }
  }

  async function submitEndDate(event: FormEvent<HTMLFormElement>, assignmentId: number) {
    event.preventDefault()
    const effectiveEndDate = endDates[assignmentId]
    if (!effectiveEndDate || selectedScheduleId === null) return
    setSaving(true)
    setError(null)
    try {
      await closeScheduleAssignment(assignmentId, effectiveEndDate)
      setNotice('Schedule assignment end date saved.')
      setEndDates((current) => ({ ...current, [assignmentId]: '' }))
      await openAssignments(selectedScheduleId)
    } catch (saveError) {
      setError(errorMessage(saveError, 'Schedule assignment could not be closed.'))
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
      setError(errorMessage(saveError, 'Holiday could not be saved.'))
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
      setError(errorMessage(saveError, 'Holiday status could not be changed.'))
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

  return (
    <section aria-labelledby="schedule-management-heading">
      <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.14em] text-primary">Admin workspace</p>
          <h1 id="schedule-management-heading" className="mt-1 text-2xl font-semibold">
            Schedules and holidays
          </h1>
          <p className="mt-2 text-sm text-muted">
            Configure effective-dated work schedules and the holiday calendar.
          </p>
        </div>
        <button className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold hover:bg-slate-50" onClick={onBack} type="button">
          Back to workspace
        </button>
      </div>

      <div className="mb-5 flex gap-2 border-b border-border" role="tablist" aria-label="Calendar management">
        <button
          aria-selected={activeTab === 'schedules'}
          className={`min-h-11 border-b-2 px-4 text-sm font-semibold ${activeTab === 'schedules' ? 'border-primary text-primary' : 'border-transparent text-muted'}`}
          onClick={() => { setActiveTab('schedules'); setError(null); setNotice(null) }}
          role="tab"
          type="button"
        >
          Schedules
        </button>
        <button
          aria-selected={activeTab === 'holidays'}
          className={`min-h-11 border-b-2 px-4 text-sm font-semibold ${activeTab === 'holidays' ? 'border-primary text-primary' : 'border-transparent text-muted'}`}
          onClick={() => { setActiveTab('holidays'); setError(null); setNotice(null) }}
          role="tab"
          type="button"
        >
          Holidays
        </button>
      </div>

      {notice && <p className="mb-4 rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2.5 text-sm text-emerald-800" role="status">{notice}</p>}
      {error && (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2.5">
          <p className="text-sm text-rose-800" role="alert">{error}</p>
          <button className="min-h-8 rounded border border-rose-300 px-3 text-xs font-semibold text-rose-800 hover:bg-rose-100" onClick={retryLoad} type="button">Retry</button>
        </div>
      )}
      {loading ? (
        <p className="py-12 text-center text-sm text-muted" role="status">Loading schedules and holidays…</p>
      ) : (
        <>
          {activeTab === 'schedules' && (
            <div role="tabpanel" aria-label="Schedules">
              {(creatingSchedule || editingSchedule) ? (
                <ScheduleEditor
                  initial={editingSchedule}
                  saving={saving}
                  onCancel={() => { setCreatingSchedule(false); setEditingSchedule(null) }}
                  onSave={saveScheduleDefinition}
                />
              ) : (
                <div className="mb-5 flex justify-end">
                  <button
                    className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white hover:bg-indigo-700"
                    onClick={() => { setCreatingSchedule(true); setError(null) }}
                    type="button"
                  >
                    Add schedule
                  </button>
                </div>
              )}
              {schedules.length === 0 ? (
                <p className="rounded-xl border border-dashed border-border bg-white p-8 text-center text-sm text-muted">
                  No schedules yet. Add a schedule to begin.
                </p>
              ) : (
                <div className="grid gap-4 lg:grid-cols-2">
                  {schedules.map((schedule) => (
                    <article className="rounded-xl border border-border bg-white p-5 shadow-card" key={schedule.id}>
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div>
                          <h2 className="text-base font-semibold">{schedule.name}</h2>
                          <p className="mt-1 text-xs font-medium text-muted">{schedule.scheduleType.replaceAll('_', ' ')}</p>
                        </div>
                        <span className={`rounded-full px-2.5 py-1 text-xs font-semibold ${schedule.active ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
                          {schedule.active ? 'Active' : 'Inactive'}
                        </span>
                      </div>
                      <dl className="mt-4 grid grid-cols-2 gap-3 text-sm">
                        <div><dt className="text-xs text-muted">Working days</dt><dd className="mt-1">{formatDays(schedule.workingDays)}</dd></div>
                        <div><dt className="text-xs text-muted">Hours</dt><dd className="mt-1">{formatScheduleHours(schedule)}</dd></div>
                        <div><dt className="text-xs text-muted">Allowed window</dt><dd className="mt-1">{formatWindow(schedule.allowedStartTime, schedule.allowedEndTime)}</dd></div>
                        <div><dt className="text-xs text-muted">Grace period</dt><dd className="mt-1">{schedule.gracePeriodMinutes === null ? 'Not configured' : `${schedule.gracePeriodMinutes} minutes`}</dd></div>
                      </dl>
                      <div className="mt-5 flex flex-wrap gap-2">
                        <button className="min-h-9 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50" onClick={() => startScheduleEdit(schedule)} type="button">Edit</button>
                        <button className="min-h-9 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50" onClick={() => void toggleSchedule(schedule)} type="button">{schedule.active ? 'Deactivate' : 'Activate'}</button>
                        <button className="min-h-9 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50" onClick={() => void openAssignments(schedule.id)} type="button">Assignments</button>
                      </div>
                      {selectedScheduleId === schedule.id && (
                        <div className="mt-5 border-t border-border pt-4">
                          <h3 className="text-sm font-semibold">Employee assignments</h3>
                          <form className="mt-3 grid gap-3 sm:grid-cols-2" onSubmit={submitAssignment}>
                            <label className="text-xs font-medium">
                              Employee
                              <select className="mt-1 min-h-10 w-full rounded-lg border border-border bg-white px-2 text-sm" required value={assignmentEmployeeId} onChange={(event) => setAssignmentEmployeeId(event.target.value)}>
                                <option value="">Choose employee</option>
                                {employees.map((employee) => (
                                  <option key={employee.id} value={employee.id}>{employee.employeeCode} — {employee.firstName} {employee.lastName}</option>
                                ))}
                              </select>
                            </label>
                            <label className="text-xs font-medium">
                              Effective from
                              <input className="mt-1 min-h-10 w-full rounded-lg border border-border px-2 text-sm" required type="date" value={effectiveFrom} onChange={(event) => setEffectiveFrom(event.target.value)} />
                            </label>
                            <label className="text-xs font-medium">
                              Effective to (inclusive, optional)
                              <input className="mt-1 min-h-10 w-full rounded-lg border border-border px-2 text-sm" type="date" min={effectiveFrom || undefined} value={effectiveTo} onChange={(event) => setEffectiveTo(event.target.value)} />
                            </label>
                            <button className="mt-auto min-h-10 rounded-lg bg-primary px-3 text-sm font-semibold text-white disabled:opacity-60" disabled={saving || !schedule.active || employees.length === 0} type="submit">
                              Assign schedule
                            </button>
                          </form>
                          {employees.length === 0 && <p className="mt-2 text-xs text-muted">No active employees are available to assign.</p>}
                          {assignments.length === 0 ? (
                            <p className="mt-4 text-sm text-muted">No assignments for this schedule.</p>
                          ) : (
                            <ul className="mt-4 divide-y divide-border">
                              {assignments.map((assignment) => (
                                <li className="py-3 text-sm" key={assignment.id}>
                                  <div className="flex flex-wrap items-center justify-between gap-2">
                                    <span className="font-medium">{assignment.employeeCode} — {assignment.employeeName}</span>
                                    <span className="text-xs text-muted">{assignment.effectiveFrom} to {assignment.effectiveTo ?? 'Open-ended'}</span>
                                  </div>
                                  {assignment.effectiveTo === null && (
                                    <form className="mt-2 flex flex-wrap items-end gap-2" onSubmit={(event) => void submitEndDate(event, assignment.id)}>
                                      <label className="text-xs font-medium">
                                        End date (inclusive)
                                        <input
                                          className="mt-1 block min-h-9 rounded-lg border border-border px-2 text-sm"
                                          min={assignment.effectiveFrom}
                                          required
                                          type="date"
                                          value={endDates[assignment.id] ?? ''}
                                          onChange={(event) => setEndDates((current) => ({ ...current, [assignment.id]: event.target.value }))}
                                        />
                                      </label>
                                      <button className="min-h-9 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50" disabled={saving} type="submit">Set end date</button>
                                    </form>
                                  )}
                                </li>
                              ))}
                            </ul>
                          )}
                          {selectedSchedule && <p className="mt-3 text-xs text-muted">Assignment date ranges are inclusive. Close an open assignment before creating a non-overlapping replacement.</p>}
                        </div>
                      )}
                    </article>
                  ))}
                </div>
              )}
            </div>
          )}

          {activeTab === 'holidays' && (
            <div role="tabpanel" aria-label="Holidays">
              {(creatingHoliday || editingHoliday) ? (
                <HolidayEditor
                  employees={employees}
                  initial={editingHoliday}
                  saving={saving}
                  onCancel={() => { setCreatingHoliday(false); setEditingHoliday(null) }}
                  onSave={saveHolidayDefinition}
                />
              ) : (
                <div className="mb-5 flex justify-end">
                  <button
                    className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white hover:bg-indigo-700"
                    onClick={() => { setCreatingHoliday(true); setError(null) }}
                    type="button"
                  >
                    Add holiday
                  </button>
                </div>
              )}
              {holidays.length === 0 && (
                <p className="rounded-xl border border-dashed border-border bg-white p-8 text-center text-sm text-muted">
                  No holidays yet. Add a holiday to begin the calendar.
                </p>
              )}
              <section aria-labelledby="holiday-calendar-heading" className="mb-6 rounded-xl border border-border bg-white p-4 shadow-card">
                <div className="mb-4 flex items-center justify-between gap-3">
                  <button
                    aria-label="Previous month"
                    className="min-h-9 rounded-lg border border-border px-3 text-sm font-semibold hover:bg-slate-50"
                    onClick={() => setCalendarMonth((month) => new Date(month.getFullYear(), month.getMonth() - 1, 1))}
                    type="button"
                  >
                    Previous
                  </button>
                  <h2 className="text-base font-semibold" id="holiday-calendar-heading">
                    {formatCalendarMonth(calendarMonth)}
                  </h2>
                  <button
                    aria-label="Next month"
                    className="min-h-9 rounded-lg border border-border px-3 text-sm font-semibold hover:bg-slate-50"
                    onClick={() => setCalendarMonth((month) => new Date(month.getFullYear(), month.getMonth() + 1, 1))}
                    type="button"
                  >
                    Next
                  </button>
                </div>
                <div className="overflow-x-auto">
                  <table
                    aria-label={`Holiday calendar for ${formatCalendarMonth(calendarMonth)}`}
                    className="w-full min-w-[630px] table-fixed border-collapse text-left text-sm"
                  >
                    <thead>
                      <tr>
                        {['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'].map((day) => (
                          <th className="border border-border bg-slate-50 px-2 py-2 text-xs font-semibold text-muted" key={day} scope="col">{day}</th>
                        ))}
                      </tr>
                    </thead>
                    <tbody>
                      {calendarRows(calendarMonth).map((week, weekIndex) => (
                        <tr key={weekIndex}>
                          {week.map((day, dayIndex) => {
                            const dayHolidays = day === null
                              ? []
                              : holidays.filter((holiday) => holiday.active
                                && holiday.holidayDate === calendarDateKey(calendarMonth, day))
                            return (
                              <td className="h-24 border border-border p-2 align-top" key={`${weekIndex}-${dayIndex}`}>
                                {day !== null && (
                                  <>
                                    <span className="text-xs font-medium text-ink">{day}</span>
                                    <ul className="mt-1 space-y-1">
                                      {dayHolidays.map((holiday) => (
                                        <li className="truncate rounded bg-indigo-50 px-1.5 py-1 text-[11px] font-medium text-primary" key={holiday.id} title={`${holiday.name} (${holiday.holidayType})`}>
                                          {holiday.name}
                                        </li>
                                      ))}
                                    </ul>
                                  </>
                                )}
                              </td>
                            )
                          })}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </section>
              {holidays.length > 0 && (
                <div className="overflow-x-auto rounded-xl border border-border bg-white shadow-card">
                  <table className="w-full min-w-[700px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase tracking-wide text-muted">
                      <tr><th className="px-4 py-3">Date</th><th className="px-4 py-3">Holiday</th><th className="px-4 py-3">Type</th><th className="px-4 py-3">Applies to</th><th className="px-4 py-3">Status</th><th className="px-4 py-3">Actions</th></tr>
                    </thead>
                    <tbody className="divide-y divide-border">
                      {holidays.map((holiday) => (
                        <tr key={holiday.id}>
                          <td className="px-4 py-3">{holiday.holidayDate}</td>
                          <td className="px-4 py-3 font-medium">{holiday.name}</td>
                          <td className="px-4 py-3">{holiday.holidayType}</td>
                          <td className="px-4 py-3">{holiday.appliesGlobally ? 'Everyone' : holiday.employees.map((employee) => employee.employeeCode).join(', ')}</td>
                          <td className="px-4 py-3">{holiday.active ? 'Active' : 'Inactive'}</td>
                          <td className="px-4 py-3">
                            <div className="flex gap-2">
                              <button className="rounded border border-border px-2 py-1 text-xs font-semibold hover:bg-slate-50" onClick={() => startHolidayEdit(holiday)} type="button">Edit</button>
                              <button className="rounded border border-border px-2 py-1 text-xs font-semibold hover:bg-slate-50" onClick={() => void toggleHoliday(holiday)} type="button">{holiday.active ? 'Deactivate' : 'Activate'}</button>
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
        </>
      )}
    </section>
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
  const [gracePeriodMinutes, setGracePeriodMinutes] = useState(initial?.gracePeriodMinutes?.toString() ?? '')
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
      workingDays: [...workingDays].sort((a, b) => a - b),
    })
  }

  function toggleDay(day: number) {
    setWorkingDays((current) => current.includes(day)
      ? current.filter((value) => value !== day)
      : [...current, day])
  }

  return (
    <form className="mb-6 rounded-xl border border-border bg-white p-5 shadow-card" onSubmit={(event) => void submit(event)}>
      <h2 className="text-lg font-semibold">{initial ? 'Edit schedule' : 'Create schedule'}</h2>
      {initial && <p className="mt-2 text-xs text-muted">A schedule with assignment history cannot be changed. Create a new schedule to preserve prior assignment meaning.</p>}
      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <label className="text-sm font-medium">
          Schedule name
          <input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" maxLength={120} required value={name} onChange={(event) => setName(event.target.value)} />
        </label>
        <label className="text-sm font-medium">
          Schedule type
          <select className="mt-1 min-h-10 w-full rounded-lg border border-border bg-white px-3" value={scheduleType} onChange={(event) => setScheduleType(event.target.value as ScheduleType)}>
            <option value="FIXED">Fixed shift</option>
            <option value="FLEXIBLE_DAILY">Flexible daily hours</option>
            <option value="FLEXIBLE_WEEKLY">Flexible weekly hours</option>
          </select>
        </label>
        {scheduleType === 'FIXED' ? (
          <>
            <label className="text-sm font-medium">Shift start<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" required type="time" value={fixedStartTime} onChange={(event) => setFixedStartTime(event.target.value)} /></label>
            <label className="text-sm font-medium">Shift end<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" required type="time" value={fixedEndTime} onChange={(event) => setFixedEndTime(event.target.value)} /></label>
          </>
        ) : (
          <label className="text-sm font-medium">
            Required minutes {scheduleType === 'FLEXIBLE_WEEKLY' ? 'per week' : 'per working day'}
            <input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" min={1} required type="number" value={requiredMinutes} onChange={(event) => setRequiredMinutes(event.target.value)} />
          </label>
        )}
        <label className="text-sm font-medium">Allowed start time (optional)<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" type="time" value={allowedStartTime} onChange={(event) => setAllowedStartTime(event.target.value)} /></label>
        <label className="text-sm font-medium">Allowed end time (optional)<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" type="time" value={allowedEndTime} onChange={(event) => setAllowedEndTime(event.target.value)} /></label>
        <label className="text-sm font-medium">Grace period in minutes (optional)<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" min={0} type="number" value={gracePeriodMinutes} onChange={(event) => setGracePeriodMinutes(event.target.value)} /></label>
      </div>
      <fieldset className="mt-5">
        <legend className="text-sm font-medium">Working days (ISO: Monday through Sunday)</legend>
        <div className="mt-2 flex flex-wrap gap-x-4 gap-y-2">
          {WEEKDAYS.map((day) => (
            <label className="inline-flex items-center gap-2 text-sm" key={day.value}>
              <input checked={workingDays.includes(day.value)} onChange={() => toggleDay(day.value)} type="checkbox" />
              {day.label}
            </label>
          ))}
        </div>
      </fieldset>
      <div className="mt-5 flex gap-2">
        <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white disabled:opacity-60" disabled={saving} type="submit">{saving ? 'Saving…' : initial ? 'Save changes' : 'Create schedule'}</button>
        <button className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold hover:bg-slate-50" onClick={onCancel} type="button">Cancel</button>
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
  const [employeeIds, setEmployeeIds] = useState<number[]>(initial?.employees.map((employee) => employee.id) ?? [])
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
    setEmployeeIds((current) => current.includes(employeeId)
      ? current.filter((id) => id !== employeeId)
      : [...current, employeeId])
  }

  return (
    <form className="mb-6 rounded-xl border border-border bg-white p-5 shadow-card" onSubmit={(event) => void submit(event)}>
      <h2 className="text-lg font-semibold">{initial ? 'Edit holiday' : 'Add holiday'}</h2>
      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <label className="text-sm font-medium">Holiday date<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" required type="date" value={holidayDate} onChange={(event) => setHolidayDate(event.target.value)} /></label>
        <label className="text-sm font-medium">Holiday name<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" maxLength={160} required value={name} onChange={(event) => setName(event.target.value)} /></label>
        <label className="text-sm font-medium">Holiday type<input className="mt-1 min-h-10 w-full rounded-lg border border-border px-3" maxLength={40} required value={holidayType} onChange={(event) => setHolidayType(event.target.value)} /></label>
      </div>
      <label className="mt-4 inline-flex items-center gap-2 text-sm font-medium">
        <input checked={appliesGlobally} onChange={(event) => { setAppliesGlobally(event.target.checked); setScopeError(null) }} type="checkbox" />
        Applies to all employees
      </label>
      {!appliesGlobally && (
        <fieldset className="mt-4 rounded-lg border border-border p-3">
          <legend className="px-1 text-sm font-medium">Select employees</legend>
          {employees.length === 0 ? (
            <p className="text-sm text-muted">No active employees are available.</p>
          ) : (
            <div className="grid gap-2 sm:grid-cols-2">
              {employees.map((employee) => (
                <label className="inline-flex items-center gap-2 text-sm" key={employee.id}>
                  <input checked={employeeIds.includes(employee.id)} onChange={() => toggleEmployee(employee.id)} type="checkbox" />
                  {employee.employeeCode} — {employee.firstName} {employee.lastName}
                </label>
              ))}
            </div>
          )}
        </fieldset>
      )}
      {scopeError && <p className="mt-2 text-sm text-rose-700" role="alert">{scopeError}</p>}
      <div className="mt-5 flex gap-2">
        <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white disabled:opacity-60" disabled={saving} type="submit">{saving ? 'Saving…' : initial ? 'Save changes' : 'Create holiday'}</button>
        <button className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold hover:bg-slate-50" onClick={onCancel} type="button">Cancel</button>
      </div>
    </form>
  )
}

function formatDays(days: number[]): string {
  return days.map((day) => WEEKDAYS.find((weekday) => weekday.value === day)?.label ?? String(day)).join(', ')
}

function formatScheduleHours(schedule: ScheduleRecord): string {
  if (schedule.scheduleType === 'FIXED') {
    return `${schedule.fixedStartTime ?? '—'}–${schedule.fixedEndTime ?? '—'}`
  }
  return `${schedule.requiredMinutes ?? '—'} min ${schedule.scheduleType === 'FLEXIBLE_WEEKLY' ? 'per week' : 'per working day'}`
}

function formatWindow(start: string | null, end: string | null): string {
  return start && end ? `${start}–${end}` : 'No window'
}

function formatCalendarMonth(month: Date): string {
  return new Intl.DateTimeFormat('en', { month: 'long', year: 'numeric' }).format(month)
}

function calendarRows(month: Date): Array<Array<number | null>> {
  const year = month.getFullYear()
  const monthIndex = month.getMonth()
  const firstWeekday = new Date(year, monthIndex, 1).getDay()
  const daysInMonth = new Date(year, monthIndex + 1, 0).getDate()
  const totalCells = Math.ceil((firstWeekday + daysInMonth) / 7) * 7
  const cells = Array.from({ length: totalCells }, (_, index) => {
    const day = index - firstWeekday + 1
    return day > 0 && day <= daysInMonth ? day : null
  })
  return Array.from({ length: totalCells / 7 }, (_, index) => cells.slice(index * 7, index * 7 + 7))
}

function calendarDateKey(month: Date, day: number): string {
  const monthNumber = String(month.getMonth() + 1).padStart(2, '0')
  const dayNumber = String(day).padStart(2, '0')
  return `${month.getFullYear()}-${monthNumber}-${dayNumber}`
}

export default ScheduleManagement
