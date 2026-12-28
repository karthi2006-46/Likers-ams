import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import ScheduleManagement from './ScheduleManagement'
import { listEmployees } from '../../api/employees'
import { createHoliday, listHolidays } from '../../api/holidays'
import { assignSchedule, createSchedule, listScheduleAssignments, listSchedules } from '../../api/schedules'

vi.mock('../../api/employees', () => ({
  listEmployees: vi.fn(),
}))

vi.mock('../../api/holidays', () => ({
  createHoliday: vi.fn(),
  listHolidays: vi.fn(),
  setHolidayActive: vi.fn(),
  updateHoliday: vi.fn(),
}))

vi.mock('../../api/schedules', () => ({
  assignSchedule: vi.fn(),
  closeScheduleAssignment: vi.fn(),
  createSchedule: vi.fn(),
  listScheduleAssignments: vi.fn(),
  listSchedules: vi.fn(),
  setScheduleActive: vi.fn(),
  updateSchedule: vi.fn(),
}))

const employeePage = {
  content: [{
    id: 42,
    loginId: 'employee-1',
    employeeCode: 'EMP-1',
    email: 'employee@example.test',
    firstName: 'Test',
    lastName: 'Employee',
    department: 'Engineering',
    designation: 'Developer',
    active: true,
    createdAtUtc: '2026-12-05T10:00:00',
    updatedAtUtc: '2026-12-05T10:00:00',
  }],
  page: 0,
  size: 100,
  totalElements: 1,
  totalPages: 1,
}

const schedulePage = {
  content: [{
    id: 8,
    name: 'Engineering weekdays',
    scheduleType: 'FIXED' as const,
    fixedStartTime: '09:00:00',
    fixedEndTime: '17:00:00',
    requiredMinutes: null,
    allowedStartTime: null,
    allowedEndTime: null,
    gracePeriodMinutes: 10,
    workingDays: [1, 2, 3, 4, 5],
    active: true,
    createdAtUtc: '2026-12-05T10:00:00',
    updatedAtUtc: '2026-12-05T10:00:00',
  }],
  page: 0,
  size: 100,
  totalElements: 1,
  totalPages: 1,
}

const emptyPage = { content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 }

describe('schedule and holiday management', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.mocked(listEmployees).mockResolvedValue(employeePage)
    vi.mocked(listSchedules).mockResolvedValue(schedulePage)
    vi.mocked(listHolidays).mockResolvedValue(emptyPage)
    vi.mocked(listScheduleAssignments).mockResolvedValue([])
  })

  it('creates a global holiday from the holiday tab', async () => {
    const user = userEvent.setup()
    render(<ScheduleManagement onBack={() => undefined} />)

    expect(await screen.findByText('Engineering weekdays')).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'Holidays' }))
    await user.click(screen.getByRole('button', { name: 'Add holiday' }))
    await user.type(screen.getByLabelText('Holiday date'), '2027-01-01')
    await user.type(screen.getByLabelText('Holiday name'), 'New Year')
    await user.type(screen.getByLabelText('Holiday type'), 'Company')
    await user.click(screen.getByRole('button', { name: 'Create holiday' }))

    await waitFor(() => expect(createHoliday).toHaveBeenCalledWith({
      holidayDate: '2027-01-01',
      name: 'New Year',
      holidayType: 'Company',
      appliesGlobally: true,
      employeeIds: [],
    }))
  })

  it('creates an employee-scoped holiday with the selected employee', async () => {
    const user = userEvent.setup()
    render(<ScheduleManagement onBack={() => undefined} />)

    await screen.findByText('Engineering weekdays')
    await user.click(screen.getByRole('tab', { name: 'Holidays' }))
    await user.click(screen.getByRole('button', { name: 'Add holiday' }))
    await user.type(screen.getByLabelText('Holiday date'), '2027-02-01')
    await user.type(screen.getByLabelText('Holiday name'), 'Regional Day')
    await user.type(screen.getByLabelText('Holiday type'), 'Regional')
    await user.click(screen.getByLabelText('Applies to all employees'))
    await user.click(screen.getByLabelText('EMP-1 — Test Employee'))
    await user.click(screen.getByRole('button', { name: 'Create holiday' }))

    await waitFor(() => expect(createHoliday).toHaveBeenCalledWith({
      holidayDate: '2027-02-01',
      name: 'Regional Day',
      holidayType: 'Regional',
      appliesGlobally: false,
      employeeIds: [42],
    }))
  })

  it('shows active holidays on the calendar and moves between months', async () => {
    const user = userEvent.setup()
    const today = new Date()
    const dateKey = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
    const nextMonth = new Date(today.getFullYear(), today.getMonth() + 1, 1)
    const nextMonthLabel = new Intl.DateTimeFormat('en', { month: 'long', year: 'numeric' }).format(nextMonth)
    vi.mocked(listHolidays).mockResolvedValue({
      content: [{
        id: 5,
        holidayDate: dateKey,
        name: 'Current holiday',
        holidayType: 'Company',
        appliesGlobally: true,
        active: true,
        employees: [],
        createdAtUtc: '2026-12-05T10:00:00',
        updatedAtUtc: '2026-12-05T10:00:00',
      }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })
    render(<ScheduleManagement onBack={() => undefined} />)

    await screen.findByText('Engineering weekdays')
    await user.click(screen.getByRole('tab', { name: 'Holidays' }))
    const currentCalendar = await screen.findByRole('table', { name: /Holiday calendar for/ })
    expect(within(currentCalendar).getByText('Current holiday')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Next month' }))
    expect(screen.getByRole('table', { name: `Holiday calendar for ${nextMonthLabel}` })).toBeInTheDocument()
  })

  it('creates a fixed schedule with selected working days', async () => {
    const user = userEvent.setup()
    render(<ScheduleManagement onBack={() => undefined} />)

    await screen.findByText('Engineering weekdays')
    await user.click(screen.getByRole('button', { name: 'Add schedule' }))
    await user.type(screen.getByLabelText('Schedule name'), 'Support shift')
    await user.type(screen.getByLabelText('Shift start'), '08:30')
    await user.type(screen.getByLabelText('Shift end'), '16:30')
    await user.click(screen.getByLabelText('Saturday'))
    await user.click(screen.getByRole('button', { name: 'Create schedule' }))

    await waitFor(() => expect(createSchedule).toHaveBeenCalledWith({
      name: 'Support shift',
      scheduleType: 'FIXED',
      fixedStartTime: '08:30',
      fixedEndTime: '16:30',
      requiredMinutes: null,
      allowedStartTime: null,
      allowedEndTime: null,
      gracePeriodMinutes: null,
      breakAllowanceMinutes: null,
      workingDays: [1, 2, 3, 4, 5, 6],
    }))
  })

  it('hides active toggles and show-inactive controls', async () => {
    render(<ScheduleManagement onBack={() => undefined} />)

    expect(await screen.findByText('Engineering weekdays')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Activate' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Show inactive')).not.toBeInTheDocument()

    await userEvent.setup().click(screen.getByRole('tab', { name: 'Holidays' }))
    expect(screen.queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
    expect(screen.queryByRole('columnheader', { name: 'Status' })).not.toBeInTheDocument()
  })

  it('assigns a schedule to one employee for the requested inclusive period', async () => {
    const user = userEvent.setup()
    render(<ScheduleManagement onBack={() => undefined} />)

    await screen.findByText('Engineering weekdays')
    await user.click(screen.getByRole('button', { name: 'Assignments' }))
    await user.selectOptions(screen.getByLabelText('Employee'), '42')
    await user.type(screen.getByLabelText('Effective from'), '2027-01-01')
    await user.type(screen.getByLabelText(/Effective to/), '2027-06-30')
    await user.click(screen.getByRole('button', { name: 'Assign schedule' }))

    await waitFor(() => expect(assignSchedule).toHaveBeenCalledWith(8, {
      employeeId: 42,
      effectiveFrom: '2027-01-01',
      effectiveTo: '2027-06-30',
    }))
  })
})
