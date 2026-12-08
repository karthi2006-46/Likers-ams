import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AuthenticatedUser } from '../../api/auth'
import AttendanceReviews from './AttendanceReviews'
import {
  decideAttendanceExplanation,
  listAdminAttendanceReviews,
  listMyAttendanceReviews,
  submitAttendanceExplanation,
} from '../../api/attendanceReviews'

vi.mock('../../api/attendanceReviews', () => ({
  correctAttendance: vi.fn(),
  decideAttendanceExplanation: vi.fn(),
  flagAttendanceForReview: vi.fn(),
  listAdminAttendanceReviews: vi.fn(),
  listMyAttendanceReviews: vi.fn(),
  submitAttendanceExplanation: vi.fn(),
}))

function renderReviews(role: AuthenticatedUser['role']) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <AttendanceReviews role={role} />
    </QueryClientProvider>,
  )
}

const pendingReview = {
  attendanceSessionId: 701,
  employeeId: 42,
  employeeName: 'Test Employee',
  employeeCode: 'EMP-42',
  workday: '2026-12-05',
  clockInAtUtc: '2026-12-05T04:00:00',
  clockOutAtUtc: '2026-12-05T12:00:00',
  reviewReason: 'Times need verification',
  explanation: null,
}

describe('attendance reviews', () => {
  afterEach(cleanup)

  it('lets an employee submit an explanation for a flagged session', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyAttendanceReviews).mockResolvedValue({
      content: [pendingReview],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(submitAttendanceExplanation).mockResolvedValue({
      id: 81,
      attendanceSessionId: 701,
      workday: '2026-12-05',
      reason: 'Clock-out terminal was unavailable',
      supportingNote: null,
      decision: 'PENDING',
      reviewerReason: null,
      createdAtUtc: '2026-12-05T12:30:00',
      reviewedAtUtc: null,
    })

    renderReviews('EMPLOYEE')
    await user.type(await screen.findByLabelText('Explanation'), 'Clock-out terminal was unavailable')
    await user.click(screen.getByRole('button', { name: 'Submit explanation' }))

    expect(submitAttendanceExplanation).toHaveBeenCalledWith(701, {
      reason: 'Clock-out terminal was unavailable',
      supportingNote: null,
    })
    expect(screen.queryByRole('button', { name: /accept/i })).not.toBeInTheDocument()
    expect(decideAttendanceExplanation).not.toHaveBeenCalled()
  })

  it('lets an admin accept an employee explanation with a recorded decision reason', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminAttendanceReviews).mockResolvedValue({
      content: [{
        ...pendingReview,
        explanation: {
          id: 82,
          attendanceSessionId: 701,
          workday: '2026-12-05',
          reason: 'Clock-out terminal was unavailable',
          supportingNote: 'IT ticket 18',
          decision: 'PENDING',
          reviewerReason: null,
          createdAtUtc: '2026-12-05T12:30:00',
          reviewedAtUtc: null,
        },
      }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })

    renderReviews('ADMIN')
    const acceptButton = await screen.findByRole('button', { name: 'Accept explanation' })
    expect(acceptButton).toBeDisabled()
    await user.type(screen.getByLabelText('Decision reason'), 'Evidence reviewed')
    expect(acceptButton).toBeEnabled()
    await user.click(acceptButton)

    expect(decideAttendanceExplanation).toHaveBeenCalledWith(
      82,
      'ACCEPTED',
      'Evidence reviewed',
    )
  })
})
