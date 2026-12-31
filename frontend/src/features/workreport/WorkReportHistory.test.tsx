import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getTrackedTasks,
  getWorkReportHistory,
  getWorkReportHistoryDetail,
} from '../../api/workReports'
import WorkReportScreen from './WorkReport'

vi.mock('../../api/workReports', () => ({
  clearWorkReportDrafts: vi.fn(),
  getTrackedTasks: vi.fn(),
  getWorkReportHistory: vi.fn(),
  getWorkReportHistoryDetail: vi.fn(),
  sendEmployeeWorkReport: vi.fn(),
  workReportDraftKey: (loginId: string) => `ams:work-report-draft:${loginId}`,
}))

const page = {
  content: [{
    id: 7,
    reportDate: '2026-12-29',
    itemCount: 2,
    completedCount: 1,
    sentAtUtc: '2026-12-29T14:00:00',
  }],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
}

const detail = {
  id: 7,
  reportDate: '2026-12-29',
  sentAtUtc: '2026-12-29T14:00:00',
  summary: 'Finished release checklist',
  tomorrowPlan: 'Review sign-off',
  items: [
    {
      title: 'Release checklist', project: 'Platform', priority: 'HIGH', minutes: 45,
      note: 'All checks passed', status: 'COMPLETED', systemStatus: 'DONE',
    },
    {
      title: 'Vendor integration', project: 'Partner', priority: 'URGENT', minutes: 0,
      note: 'Waiting', status: 'BLOCKED', systemStatus: 'ON_HOLD',
    },
  ],
  attendance: {
    recorded: true,
    scheduleLabel: 'General Shift (09:00 - 18:00)',
    firstSignIn: '09:08',
    lastSignOut: '18:45',
    sessions: [],
    loginTime: '9h 37m',
    breakTime: '1h 00m',
    netWorkTime: '8h 37m',
    lateBy: 'On time',
    overtime: '0h 37m',
  },
}

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <WorkReportScreen loginId="employee-1" />
    </QueryClientProvider>,
  )
}

describe('employee work report history', () => {
  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  beforeEach(() => {
    vi.mocked(getTrackedTasks).mockResolvedValue({
      today: '2026-12-29', reportDate: '2026-12-29', tasks: [],
    })
    vi.mocked(getWorkReportHistory).mockResolvedValue(page)
    vi.mocked(getWorkReportHistoryDetail).mockResolvedValue(detail)
  })

  it('defaults to the New report tab and switches to History with Daily selected', async () => {
    const user = userEvent.setup()
    renderPage()

    expect(screen.getByRole('tab', { name: 'New report' })).toHaveAttribute('aria-selected', 'true')
    expect(getWorkReportHistory).not.toHaveBeenCalled()

    await user.click(screen.getByRole('tab', { name: 'History' }))

    expect(screen.getByRole('tab', { name: 'History' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('button', { name: 'Daily' })).toHaveAttribute('aria-pressed', 'true')
    expect(getWorkReportHistory).toHaveBeenCalledWith('DAILY', expect.any(String), 0)
    expect(await screen.findByText('2026-12-29')).toBeInTheDocument()
    expect(screen.getByText('2')).toBeInTheDocument()
    expect(screen.getByText('1')).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'View' })).toHaveLength(1)
  })

  it('shows read-only details with status pills, tomorrow plan and attendance durations', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('tab', { name: 'History' }))
    await user.click(await screen.findByRole('button', { name: 'View' }))

    expect(await screen.findByText('Finished release checklist')).toBeInTheDocument()
    expect(screen.getByText('Review sign-off')).toBeInTheDocument()
    expect(screen.getByText('Completed')).toBeInTheDocument()
    expect(screen.getByText('Blocked')).toBeInTheDocument()
    expect(screen.getByText(/0h 45m/)).toBeInTheDocument()
    expect(screen.getByText('8h 37m')).toBeInTheDocument()
    expect(screen.getByText('09:08')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /edit|delete|resend/i })).not.toBeInTheDocument()
  })

  it('shows an empty state when there are no reports in the period', async () => {
    vi.mocked(getWorkReportHistory).mockResolvedValueOnce({
      content: [], page: 0, size: 20, totalElements: 0, totalPages: 0,
    })
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('tab', { name: 'History' }))
    expect(await screen.findByText('No reports in this period')).toBeInTheDocument()
  })

  it('shows a clear message on 404', async () => {
    vi.mocked(getWorkReportHistoryDetail).mockRejectedValueOnce({
      response: { status: 404, data: { message: 'Work report not found.' } },
    })
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('tab', { name: 'History' }))
    await user.click(await screen.findByRole('button', { name: 'View' }))
    expect(await screen.findByText('This report is not available in your history.')).toBeInTheDocument()
  })
})
