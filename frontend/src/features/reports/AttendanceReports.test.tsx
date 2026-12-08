import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { getAttendanceReport } from '../../api/reports'
import AttendanceReports from './AttendanceReports'

vi.mock('../../api/reports', () => ({
  getAttendanceReport: vi.fn(),
}))

describe('attendance reports', () => {
  afterEach(cleanup)

  it('shows recorded attendance totals and runs the selected period', async () => {
    const user = userEvent.setup()
    vi.mocked(getAttendanceReport).mockResolvedValue({
      period: 'DAILY',
      from: '2026-12-05',
      to: '2026-12-05',
      generatedAtUtc: '2026-12-05T12:00:00',
      totalSessions: 1,
      completedSessions: 1,
      totalWorkedSeconds: 28800,
      totalBreakSeconds: 3600,
      employees: [{
        employeeId: 42,
        employeeCode: 'EMP-42',
        employeeName: 'Ada Lovelace',
        sessionCount: 1,
        completedSessionCount: 1,
        workedSeconds: 28800,
        breakSeconds: 3600,
      }],
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <AttendanceReports role="ADMIN" />
      </QueryClientProvider>,
    )

    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument()
    expect(screen.getAllByText('8h 0m')).toHaveLength(2)
    expect(screen.getAllByText('1h 0m')).toHaveLength(2)

    const date = screen.getByLabelText('Report date')
    await user.selectOptions(screen.getByLabelText('Report period'), 'WEEKLY')
    await user.click(screen.getByRole('button', { name: 'Run report' }))

    expect(getAttendanceReport).toHaveBeenLastCalledWith('WEEKLY', (date as HTMLInputElement).value, 'ADMIN')
  })

  it('explains an empty report without inferring absences', async () => {
    vi.mocked(getAttendanceReport).mockResolvedValue({
      period: 'DAILY',
      from: '2026-12-05',
      to: '2026-12-05',
      generatedAtUtc: '2026-12-05T12:00:00',
      totalSessions: 0,
      completedSessions: 0,
      totalWorkedSeconds: 0,
      totalBreakSeconds: 0,
      employees: [],
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <AttendanceReports role="ADMIN" />
      </QueryClientProvider>,
    )

    expect(await screen.findByText('No attendance sessions found for this period.')).toBeInTheDocument()
    expect(screen.getByText(/Missing sessions and pay classifications are not inferred/)).toBeInTheDocument()
  })
})
