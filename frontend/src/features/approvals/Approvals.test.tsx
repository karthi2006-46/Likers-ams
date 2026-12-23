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
import { listAdminExtensionRequests } from '../../api/tasks'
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
})

