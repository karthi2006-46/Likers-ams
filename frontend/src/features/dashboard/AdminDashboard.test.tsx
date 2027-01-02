import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getTeamAttendance,
  listAdminCorrections,
  type AttendanceRecord,
} from '../../api/attendance'
import { listAdminExtensionRequests, listOverdueTaskAssignments } from '../../api/tasks'
import { SessionContext } from '../../app/session'
import { AdminDashboard } from './AdminDashboard'

vi.mock('../../api/attendance', () => ({
  getTeamAttendance: vi.fn(),
  listAdminCorrections: vi.fn(),
}))

vi.mock('../../api/tasks', () => ({
  listAdminExtensionRequests: vi.fn(),
  listOverdueTaskAssignments: vi.fn(),
}))

const user = { loginId: 'admin', role: 'ADMIN' as const, mustChangePassword: false }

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
      breakTone: 'RED',
      lateTone: 'RED',
      shortfallTone: 'NEUTRAL',
      overtimeTone: 'NEUTRAL',
      lateLabel: 'Late by 30 min',
      netWorkLabel: 'Required net work met',
      breakLabel: 'Over break allowance',
      shortfallLabel: 'No shortfall',
      overtimeLabel: 'No overtime',
    },
    ...overrides,
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SessionContext.Provider value={{ user, signOut: vi.fn(), signingOut: false }}>
          <AdminDashboard />
        </SessionContext.Provider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('admin dashboard', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.mocked(listOverdueTaskAssignments).mockResolvedValue(page([]))
  })

  it('shows a loading state', () => {
    vi.mocked(getTeamAttendance).mockReturnValue(new Promise(() => {}))
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(screen.getByText('Loading team attendance…')).toBeInTheDocument()
  })

  it('renders an empty team without inventing absence', async () => {
    vi.mocked(getTeamAttendance).mockResolvedValue(page([]))
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No attendance to show yet')).toBeInTheDocument()
    expect(screen.getByText('Absent today')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(getTeamAttendance).mockRejectedValue(new Error('offline'))
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Team summary unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('pages the team roster instead of hiding employees after the first page', async () => {
    const user = userEvent.setup()
    vi.mocked(getTeamAttendance).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 101,
      totalPages: 2,
    })
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))
    vi.mocked(listOverdueTaskAssignments).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Showing 1–100 of 101 employees')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Next employees' }))
    await waitFor(() => expect(getTeamAttendance).toHaveBeenLastCalledWith(1))
  })

  it('summarizes late, break and pending approval signals', async () => {
    vi.mocked(getTeamAttendance).mockResolvedValue(
      page([
        {
          employeeId: 42,
          employeeCode: 'EMP-42',
          employeeName: 'Ada Lovelace',
          department: 'Engineering',
          designation: 'Engineer',
          attendance: attendance(),
        },
        {
          employeeId: 43,
          employeeCode: 'EMP-43',
          employeeName: 'Grace Hopper',
          department: null,
          designation: null,
          attendance: attendance({
            employeeId: 43,
            id: null,
            state: 'NOT_STARTED',
            clockInAtUtc: null,
            breaks: [],
            dayResultStatus: 'ABSENT',
            metrics: undefined,
          }),
        },
      ]),
    )
    vi.mocked(listAdminCorrections).mockResolvedValue(
      page([
        {
          id: 1,
          employeeId: 42,
          attendanceSessionId: 701,
          workday: '2026-12-05',
          type: 'INCORRECT_CLOCK_OUT',
          status: 'PENDING',
          reason: 'Wrong sign-out',
          requestedClockInAtUtc: null,
          requestedClockOutAtUtc: null,
          requestedWorkday: null,
          breakId: null,
          requestedBreakStartedAtUtc: null,
          requestedBreakEndedAtUtc: null,
          requestedAtUtc: '2026-12-05T10:00:00',
          reviewedBy: null,
          reviewedAtUtc: null,
          reviewerReason: null,
        },
      ]),
    )
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(
      page([
        {
          id: 2,
          taskAssignmentId: 9,
          employeeId: 42,
          requestedDays: 1,
          approvedDays: null,
          reason: 'Blocked',
          status: 'PENDING',
          reviewerReason: null,
          requestedAtUtc: '2026-12-05T10:00:00',
          reviewedAtUtc: null,
          effectiveDueOn: null,
        },
      ]),
    )

    renderPage()

    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument()
    expect(screen.getByText('2 requests awaiting a decision')).toBeInTheDocument()
    expect(screen.getByText('Missing sign-out')).toBeInTheDocument()
    expect(screen.getByText('Breaks over limit')).toBeInTheDocument()
  })

  it('shows no schedule assigned next to days without a schedule and no review wording', async () => {
    vi.mocked(getTeamAttendance).mockResolvedValue(
      page([
        {
          employeeId: 42,
          employeeCode: 'EMP-42',
          employeeName: 'Ada Lovelace',
          department: 'Engineering',
          designation: 'Engineer',
          attendance: attendance({
            metrics: { ...attendance().metrics!, scheduleMissing: true },
          }),
        },
      ]),
    )
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No schedule assigned')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Work reports' })).not.toBeInTheDocument()
  })
})

