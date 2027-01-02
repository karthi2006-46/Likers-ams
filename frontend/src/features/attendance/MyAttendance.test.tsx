import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  cancelCorrection,
  getAttendanceHistory,
  listMyCorrections,
  submitCorrection,
  type AttendanceRecord,
  type CorrectionRequest,
} from '../../api/attendance'
import MyAttendance from './MyAttendance'

vi.mock('../../api/attendance', () => ({
  cancelCorrection: vi.fn(),
  getAttendanceHistory: vi.fn(),
  listMyCorrections: vi.fn(),
  submitCorrection: vi.fn(),
}))

function record(overrides: Partial<AttendanceRecord> = {}): AttendanceRecord {
  return {
    id: 701,
    employeeId: 42,
    workday: '2026-12-02',
    clockInAtUtc: '2026-12-02T03:30:00',
    clockOutAtUtc: '2026-12-02T12:30:00',
    timezoneId: 'Asia/Kolkata',
    state: 'COMPLETED',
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
      late: false,
      lateMinutes: 0,
      netWorkTone: 'GREEN',
      breakTone: 'YELLOW',
      lateTone: 'NEUTRAL',
      shortfallTone: 'NEUTRAL',
      overtimeTone: 'NEUTRAL',
      lateLabel: 'On time',
      netWorkLabel: 'Required net work met',
      breakLabel: 'Within break allowance',
      shortfallLabel: 'No shortfall',
      overtimeLabel: 'No overtime',
    },
    ...overrides,
  }
}

function correction(overrides: Partial<CorrectionRequest> = {}): CorrectionRequest {
  return {
    id: 5,
    employeeId: 42,
    attendanceSessionId: 701,
    workday: '2026-12-02',
    type: 'INCORRECT_CLOCK_OUT',
    status: 'PENDING',
    reason: 'I forgot to sign out.',
    requestedClockInAtUtc: null,
    requestedClockOutAtUtc: '2026-12-02T13:00:00',
    requestedWorkday: null,
    breakId: null,
    requestedBreakStartedAtUtc: null,
    requestedBreakEndedAtUtc: null,
    requestedAtUtc: '2026-12-02T14:00:00',
    reviewedBy: null,
    reviewedAtUtc: null,
    reviewerReason: null,
    ...overrides,
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: 1 }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <MyAttendance />
    </QueryClientProvider>,
  )
}

describe('my attendance', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(getAttendanceHistory).mockReturnValue(new Promise(() => {}))
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    expect(screen.getByText('Loading your attendance…')).toBeInTheDocument()
  })

  it('shows empty history and empty corrections', async () => {
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No attendance in this period')).toBeInTheDocument()
    expect(await screen.findByText(/No correction requests yet/)).toBeInTheDocument()
  })

  it('shows absent and incomplete day results from history', async () => {
    vi.mocked(getAttendanceHistory).mockResolvedValue(
      page([
        record({
          id: null,
          state: 'NOT_STARTED',
          clockInAtUtc: null,
          clockOutAtUtc: null,
          dayResultStatus: 'ABSENT',
          incomplete: true,
        }),
      ]),
    )
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    expect((await screen.findAllByText('Absent')).length).toBeGreaterThan(0)
    expect((await screen.findAllByText('Incomplete')).length).toBeGreaterThan(0)
  })

  it('shows no schedule assigned next to days without a schedule', async () => {
    vi.mocked(getAttendanceHistory).mockResolvedValue(
      page([
        record({
          metrics: { ...record().metrics!, scheduleMissing: true },
        }),
      ]),
    )
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No schedule assigned')).toBeInTheDocument()
  })

  it('shows a retryable error when history fails', async () => {
    vi.mocked(getAttendanceHistory).mockRejectedValue(new Error('offline'))
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Attendance history unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('switches from a day range to a month range', async () => {
    const user = userEvent.setup()
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([]))
    vi.mocked(listMyCorrections).mockResolvedValue(page([]))

    renderPage()

    await user.click(await screen.findByRole('tab', { name: 'Month' }))
    fireEvent.change(screen.getByLabelText('Month', { selector: 'input' }), {
      target: { value: '2026-11' },
    })

    await waitFor(() =>
      expect(getAttendanceHistory).toHaveBeenLastCalledWith({
        from: '2026-11-01',
        to: '2026-11-30',
        size: 100,
      }),
    )
  })

  it('cancels a pending request and submits a new correction', async () => {
    const user = userEvent.setup()
    vi.mocked(getAttendanceHistory).mockResolvedValue(page([record()]))
    vi.mocked(listMyCorrections).mockResolvedValue(page([correction()]))
    vi.mocked(cancelCorrection).mockResolvedValue(correction({ status: 'CANCELLED' }))
    vi.mocked(submitCorrection).mockResolvedValue(correction({ id: 6 }))

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(cancelCorrection).toHaveBeenCalledWith(5, expect.anything()))

    await user.click(screen.getByRole('button', { name: 'Correct' }))
    await user.type(screen.getByLabelText('Reason'), 'The sign-out time is wrong.')
    await user.click(screen.getByRole('button', { name: 'Submit request' }))

    expect(submitCorrection).toHaveBeenCalledWith(
      701,
      expect.objectContaining({
        type: 'INCORRECT_CLOCK_OUT',
        reason: 'The sign-out time is wrong.',
      }),
    )
  })
})
