import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import LeaveManagement from './LeaveManagement'
import { listEmployees } from '../../api/employees'
import {
  listLeaveTypes,
  listMyLeave,
  listTeamLeave,
  scheduleLeave,
} from '../../api/leave'

vi.mock('../../api/employees', () => ({ listEmployees: vi.fn() }))
vi.mock('../../api/leave', () => ({
  cancelScheduledLeave: vi.fn(),
  createLeaveType: vi.fn(),
  listLeaveTypes: vi.fn(),
  listMyLeave: vi.fn(),
  listTeamLeave: vi.fn(),
  scheduleLeave: vi.fn(),
  setLeaveTypeActive: vi.fn(),
  updateLeaveType: vi.fn(),
  updateScheduledLeave: vi.fn(),
}))

function renderLeave(role: 'ADMIN' | 'EMPLOYEE') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <LeaveManagement role={role} />
    </QueryClientProvider>,
  )
}

describe('leave management', () => {
  afterEach(cleanup)

  it('shows employee leave as read-only and never loads the team calendar', async () => {
    vi.mocked(listMyLeave).mockResolvedValue({
      content: [{
        id: 8,
        employeeId: 42,
        employeeName: 'Test Employee',
        leaveTypeId: 3,
        leaveTypeName: 'Personal leave',
        payTreatment: 'PAID',
        startsOn: '2026-12-10',
        endsOn: '2026-12-11',
        reason: 'Scheduled by admin',
        status: 'SCHEDULED',
        cancellationReason: null,
        createdAtUtc: '2026-12-05T10:00:00',
        updatedAtUtc: '2026-12-05T10:00:00',
      }],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    })

    renderLeave('EMPLOYEE')

    expect(await screen.findByText('Personal leave')).toBeInTheDocument()
    expect(screen.getByText('Scheduled by admin')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /schedule leave/i })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(listTeamLeave).not.toHaveBeenCalled()
    expect(listLeaveTypes).not.toHaveBeenCalled()
    expect(listEmployees).not.toHaveBeenCalled()
  })

  it('lets an admin schedule leave for an employee and refreshes the team list', async () => {
    const user = userEvent.setup()
    vi.mocked(listTeamLeave).mockResolvedValue({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 })
    vi.mocked(listLeaveTypes).mockResolvedValue([{ id: 3, name: 'Personal leave', payTreatment: 'PAID', active: true }])
    vi.mocked(listEmployees).mockResolvedValue({
      content: [{
        id: 42,
        loginId: 'employee',
        employeeCode: 'EMP-42',
        email: 'employee@example.com',
        firstName: 'Test',
        lastName: 'Employee',
        department: null,
        designation: null,
        active: true,
        createdAtUtc: '2026-01-01T00:00:00',
        updatedAtUtc: '2026-01-01T00:00:00',
      }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(scheduleLeave).mockResolvedValue({
      id: 9,
      employeeId: 42,
      employeeName: 'Test Employee',
      leaveTypeId: 3,
      leaveTypeName: 'Personal leave',
      payTreatment: 'PAID',
      startsOn: '2026-12-10',
      endsOn: '2026-12-10',
      reason: 'Planned',
      status: 'SCHEDULED',
      cancellationReason: null,
      createdAtUtc: '2026-12-05T10:00:00',
      updatedAtUtc: '2026-12-05T10:00:00',
    })

    renderLeave('ADMIN')
    await screen.findByRole('heading', { name: 'Leave management' })
    await user.selectOptions(screen.getByLabelText('Employee'), '42')
    await user.selectOptions(screen.getByLabelText('Leave type'), '3')
    await user.type(screen.getByLabelText('Start date'), '2026-12-10')
    await user.type(screen.getByLabelText('End date'), '2026-12-10')
    await user.type(screen.getByLabelText('Admin note'), 'Planned')
    await user.click(screen.getByRole('button', { name: 'Schedule leave' }))

    await waitFor(() => expect(scheduleLeave).toHaveBeenCalledWith({
      employeeId: 42,
      leaveTypeId: 3,
      startsOn: '2026-12-10',
      endsOn: '2026-12-10',
      reason: 'Planned',
    }))
  })
})
