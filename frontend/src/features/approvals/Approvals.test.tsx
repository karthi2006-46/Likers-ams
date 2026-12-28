import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  decideAdminCorrection,
  listAdminCorrections,
  type CorrectionRequest,
} from '../../api/attendance'
import {
  listAdminAttendanceReviews,
} from '../../api/attendanceReviews'
import { listAdminExtensionRequests, type TaskExtension } from '../../api/tasks'
import Approvals from './Approvals'

vi.mock('../../api/attendance', () => ({
  decideAdminCorrection: vi.fn(),
  listAdminCorrections: vi.fn(),
}))

vi.mock('../../api/attendanceReviews', () => ({
  decideAttendanceExplanation: vi.fn(),
  listAdminAttendanceReviews: vi.fn(),
}))

vi.mock('../../api/tasks', () => ({
  decideExtensionRequest: vi.fn(),
  listAdminExtensionRequests: vi.fn(),
}))

function correction(overrides: Partial<CorrectionRequest> = {}): CorrectionRequest {
  return {
    id: 7,
    employeeId: 42,
    attendanceSessionId: 701,
    workday: '2026-12-02',
    type: 'INCORRECT_CLOCK_OUT',
    status: 'PENDING',
    reason: 'The sign-out time is wrong.',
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

function extension(overrides: Partial<TaskExtension> = {}): TaskExtension {
  return {
    id: 12,
    taskAssignmentId: 901,
    employeeId: 42,
    employeeName: 'Ada Lovelace',
    employeeCode: 'EMP-42',
    department: 'Engineering',
    reviewedByName: 'Admin User',
    taskTitleSnapshot: 'Prepare release notes',
    requestedDays: 3,
    approvedDays: 2,
    reason: 'Blocked by client',
    status: 'APPROVED',
    reviewerReason: 'Approved two days',
    requestedAtUtc: '2026-12-02T10:00:00',
    reviewedAtUtc: '2026-12-03T11:00:00',
    effectiveDueOn: '2026-12-12',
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
      <Approvals />
    </QueryClientProvider>,
  )
}

describe('approvals', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.mocked(listAdminAttendanceReviews).mockResolvedValue(page([]))
  })

  it('shows a loading state', () => {
    vi.mocked(listAdminCorrections).mockReturnValue(new Promise(() => {}))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(screen.getByText('Loading approvals…')).toBeInTheDocument()
  })

  it('shows both empty queues', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No correction requests')).toBeInTheDocument()
    await user.click(screen.getByRole('tab', { name: 'Extensions (0)' }))
    expect(await screen.findByText('No extension requests')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(listAdminCorrections).mockRejectedValue(new Error('offline'))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Approvals unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('pages the correction queue instead of hiding rows after the first page', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminCorrections).mockResolvedValue({
      content: [correction()],
      page: 0,
      size: 100,
      totalElements: 101,
      totalPages: 2,
    })
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Showing 1–100 of 101 correction requests')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Next correction requests' }))
    await waitFor(() =>
      expect(listAdminCorrections).toHaveBeenLastCalledWith(1, 100, 'DAILY', expect.any(String)),
    )
  })

  it('approves a correction with a reason', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminCorrections).mockResolvedValue(page([correction()]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))
    vi.mocked(decideAdminCorrection).mockResolvedValue(correction({ status: 'APPROVED' }))

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Approve' }))
    await user.type(screen.getByLabelText('Reason'), 'Verified against the timesheet')
    await user.click(screen.getByRole('button', { name: 'Approve request' }))

    await waitFor(() =>
      expect(decideAdminCorrection).toHaveBeenCalledWith(
        7,
        'APPROVED',
        'Verified against the timesheet',
      ),
    )
  })

  it('shows full correction details per row', async () => {
    vi.mocked(listAdminCorrections).mockResolvedValue(page([correction({
      employeeName: 'Ada Lovelace',
      employeeCode: 'EMP-42',
      department: 'Engineering',
      originalClockInAtUtc: '2026-12-02T09:00:00',
      originalClockOutAtUtc: '2026-12-02T17:00:00',
      requestedClockOutAtUtc: '2026-12-02T18:00:00',
      reviewedBy: 9,
      reviewedByName: 'Admin User',
      reviewedAtUtc: '2026-12-03T11:00:00',
      reviewerReason: 'Verified with badge data',
    })]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText(/Correction #7 · Ada Lovelace/)).toBeInTheDocument()
    expect(screen.getByText(/EMP-42/)).toBeInTheDocument()
    expect(screen.getByText('Engineering')).toBeInTheDocument()
    expect(screen.getByText('Incorrect sign-out')).toBeInTheDocument()
    expect(screen.getByText('Original sign-out')).toBeInTheDocument()
    expect(screen.getByText('Requested sign-out')).toBeInTheDocument()
    expect(screen.getByText('Decided by')).toBeInTheDocument()
    expect(screen.getByText('Admin User')).toBeInTheDocument()
    expect(screen.getByText('Verified with badge data')).toBeInTheDocument()
  })

  it('shows full extension details and sends the selected period', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminCorrections).mockResolvedValue(page([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(page([extension()]))

    renderPage()

    await user.click(await screen.findByRole('tab', { name: /Extensions/ }))
    expect(await screen.findByText(/Extension #12 · Ada Lovelace/)).toBeInTheDocument()
    expect(screen.getByText('Prepare release notes')).toBeInTheDocument()
    expect(screen.getByText('Approved two days')).toBeInTheDocument()
    expect(screen.getByText('Admin User')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Monthly' }))

    await waitFor(() =>
      expect(listAdminExtensionRequests).toHaveBeenLastCalledWith(
        0,
        100,
        'MONTHLY',
        expect.any(String),
      ),
    )
  })
})

