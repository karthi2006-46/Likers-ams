import { cleanup, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { getAttendanceHistory, getTodayAttendance, type AttendanceRecord } from '../../api/attendance'
import { listMyTaskAssignments } from '../../api/tasks'
import { SessionContext } from '../../app/session'
import { EmployeeDashboard } from './EmployeeDashboard'

vi.mock('../../api/attendance', () => ({
  clockIn: vi.fn(),
  clockOut: vi.fn(),
  endBreak: vi.fn(),
  getAttendanceHistory: vi.fn(),
  getTodayAttendance: vi.fn(),
  startBreak: vi.fn(),
}))

vi.mock('../../api/tasks', () => ({
  listMyTaskAssignments: vi.fn(),
}))

const user = { loginId: 'employee-1', role: 'EMPLOYEE' as const, mustChangePassword: false }

function attendance(overrides: Partial<AttendanceRecord> = {}): AttendanceRecord {
  return {
    id: 701,
    employeeId: 42,
    workday: '2026-12-05',
    clockInAtUtc: '2026-12-05T03:30:00',
    clockOutAtUtc: null,
    timezoneId: 'Asia/Kolkata',
    state: 'WORKING',
    workedSeconds: 28800,
    breakSeconds: 3600,
    breaks: [],
    dayType: 'WORKING_DAY',
    metrics: {
      loginSeconds: 32400,
      breakSeconds: 3600,
      netWorkSeconds: 28800,
      requiredNetSeconds: 28800,
      breakAllowanceSeconds: 3600,
      shortfallSeconds: 0,
      overtimeSeconds: 0,
      late: true,
      lateMinutes: 30,
      netWorkTone: 'GREEN',
      breakTone: 'YELLOW',
      lateTone: 'RED',
      shortfallTone: 'NEUTRAL',
      overtimeTone: 'NEUTRAL',
      lateLabel: 'Late by 30 min',
      netWorkLabel: 'Required net work met',
      breakLabel: 'Within break allowance',
      shortfallLabel: 'No shortfall',
      overtimeLabel: 'No overtime',
    },
    ...overrides,
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: 1 }
}

function renderDashboard() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SessionContext.Provider value={{ user, signOut: vi.fn(), signingOut: false }}>
          <EmployeeDashboard />
        </SessionContext.Provider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('employee dashboard', () => {
  afterEach(cleanup)

  it('shows a loading state while today’s attendance is loading', () => {
    vi.mocked(getTodayAttendance).mockReturnValue(new Promise(() => {}))
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))

    renderDashboard()

    expect(screen.getByText('Loading your attendance…')).toBeInTheDocument()
  })

  it('explains an empty day without inventing an absence', async () => {
    vi.mocked(getTodayAttendance).mockResolvedValue(
      attendance({
        id: null,
        clockInAtUtc: null,
        state: 'NOT_STARTED',
        workedSeconds: 0,
        breakSeconds: 0,
        metrics: undefined,
      }),
    )
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))

    renderDashboard()

    expect(await screen.findByText(/Attendance has not started/)).toBeInTheDocument()
    expect(screen.getByText('No open tasks')).toBeInTheDocument()
    expect(screen.getByText('No attendance history yet.')).toBeInTheDocument()
  })

  it('shows a retryable error when attendance cannot be loaded', async () => {
    vi.mocked(getTodayAttendance).mockRejectedValue(new Error('offline'))
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))

    renderDashboard()

    expect(await screen.findByText('Attendance unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('shows leave, late, metrics and an overdue task', async () => {
    vi.mocked(getTodayAttendance).mockResolvedValue(
      attendance({ dayType: 'LEAVE', breaks: [] }),
    )
    vi.mocked(getAttendanceHistory).mockResolvedValue(
      page([attendance({ id: 700, workday: '2026-12-04', state: 'COMPLETED' })]),
    )
    vi.mocked(listMyTaskAssignments).mockResolvedValue(
      page([
        {
          id: 9,
          taskId: 3,
          taskTitleSnapshot: 'Prepare payroll inputs',
          description: null,
          projectName: 'Payroll',
          priority: 'HIGH',
          dueOn: '2026-12-01',
          employeeId: 42,
          employeeName: 'Test Employee',
          scheduledFor: '2026-12-02',
          status: 'IN_PROGRESS',
          assignedBy: 1,
          assignedAtUtc: '2026-12-01T10:00:00',
          updatedAtUtc: '2026-12-02T10:00:00',
          effectiveDueOn: '2026-12-01',
          overdue: true,
          totalWorkedSeconds: 3600,
        },
      ]),
    )

    renderDashboard()

    expect(await screen.findAllByText('Today is leave')).not.toHaveLength(0)
    expect(screen.getAllByText('Late by 0h 30m').length).toBeGreaterThan(0)
    expect(screen.getAllByText('0h 30m').length).toBeGreaterThan(0)
    expect(screen.queryByText('30m')).not.toBeInTheDocument()
    expect(screen.getByText('Prepare payroll inputs')).toBeInTheDocument()
    expect(screen.getAllByText('Overdue').length).toBeGreaterThan(0)
    expect(screen.getByText(/Required 8h 0m/)).toBeInTheDocument()
  })

  it('shows absent, incomplete and the shift window from the server', async () => {
    vi.mocked(getTodayAttendance).mockResolvedValue(
      attendance({
        dayType: 'WORKING_DAY',
        dayResultStatus: 'ABSENT',
        incomplete: true,
        needsReview: true,
        scheduleType: 'FIXED',
        shiftStartTime: '09:00',
        shiftEndTime: '17:00',
        shiftSeconds: 8 * 3600,
      }),
    )
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))

    renderDashboard()

    expect(await screen.findByText('Absent today.')).toBeInTheDocument()
    expect(screen.getByText('Incomplete day.')).toBeInTheDocument()
    expect(screen.getByText('9:00 AM – 5:00 PM')).toBeInTheDocument()
    expect(screen.getByText('8h 0m shift')).toBeInTheDocument()
  })

  it('has no Sign out button on the dashboard', async () => {
    vi.mocked(getTodayAttendance).mockResolvedValue(attendance())
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))

    renderDashboard()

    await screen.findByText("Today's attendance")
    expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Start break' })).toBeInTheDocument()
  })
})
