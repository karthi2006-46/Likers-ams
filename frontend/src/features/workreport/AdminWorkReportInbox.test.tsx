import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getAdminWorkReportHistoryDetail,
  listAdminWorkReportHistory,
  listMissingAdminWorkReportHistory,
} from '../../api/adminWorkReportHistory'
import { listEmployees } from '../../api/employees'
import AdminWorkReportInbox from './AdminWorkReportInbox'

vi.mock('../../api/adminWorkReportHistory', () => ({
  getAdminWorkReportHistoryDetail: vi.fn(),
  listAdminWorkReportHistory: vi.fn(),
  listMissingAdminWorkReportHistory: vi.fn(),
}))

vi.mock('../../api/employees', () => ({ listEmployees: vi.fn() }))

const page = {
  content: [{
    id: 7,
    employeeName: 'Ada Lovelace',
    employeeCode: 'EMP-42',
    department: 'Engineering',
    reportDate: '2026-12-29',
    itemCount: 4,
    completedCount: 1,
    inProgressCount: 1,
    notStartedCount: 1,
    blockedCount: 1,
    tomorrowPlanPresent: true,
    sentAtCompanyTime: '29 Dec 2026, 18:30 Asia/Kolkata',
  }],
  summary: { totalReports: 1, distinctEmployees: 1, completed: 1, inProgress: 1, notStarted: 1, blocked: 1 },
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
}

const detail = {
  id: 7,
  employee: {
    employeeId: 42,
    employeeCode: 'EMP-42',
    firstName: 'Ada',
    lastName: 'Lovelace',
    department: 'Engineering',
    designation: 'Engineer',
  },
  reportDate: '2026-12-29',
  sentAtCompanyTime: '29 Dec 2026, 18:30 Asia/Kolkata',
  summary: 'Finished release checklist',
  itemCount: 2,
  completedCount: 1,
  inProgressCount: 0,
  notStartedCount: 0,
  blockedCount: 1,
  items: [
    {
      title: 'Release checklist', project: 'Platform', priority: 'HIGH', minutes: 45,
      note: 'All checks passed', status: 'COMPLETED', systemStatus: 'DONE',
    },
    {
      title: 'Vendor integration', project: 'Partner', priority: 'URGENT', minutes: 0,
      note: 'Waiting on vendor', status: 'BLOCKED', systemStatus: 'ON_HOLD',
    },
  ],
  tomorrowPlanPresent: true,
  tomorrowPlan: 'Review sign-off',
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
      <AdminWorkReportInbox />
    </QueryClientProvider>,
  )
}

describe('admin Work Report Inbox', () => {
  beforeEach(() => {
    vi.mocked(listEmployees).mockResolvedValue({
      content: [{
        id: 42, loginId: 'ada', employeeCode: 'EMP-42', email: 'ada@example.test',
        firstName: 'Ada', lastName: 'Lovelace', department: 'Engineering',
        designation: 'Engineer', active: true, createdAtUtc: '2026-01-01T00:00:00',
        updatedAtUtc: '2026-01-01T00:00:00',
      }],
      page: 0, size: 100, totalElements: 1, totalPages: 1,
    })
    vi.mocked(listAdminWorkReportHistory).mockResolvedValue(page)
    vi.mocked(getAdminWorkReportHistoryDetail).mockResolvedValue(detail)
    vi.mocked(listMissingAdminWorkReportHistory).mockResolvedValue({
      date: '2026-12-29',
      content: [{
        employeeId: 9, employeeCode: 'EMP-09', employeeName: 'Grace Hopper', department: 'Platform',
      }],
    })
  })

  afterEach(() => {
    cleanup()
    vi.clearAllMocks()
  })

  it('defaults to Daily and sends period, date and employee filters', async () => {
    const user = userEvent.setup()
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Work Report Inbox' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Daily' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('combobox', { name: 'Employee' })).toHaveTextContent('All employees')
    expect(listAdminWorkReportHistory).toHaveBeenCalledWith({
      period: 'DAILY', page: 0, size: 20,
    })
    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument()
    expect(screen.getByText('29 Dec 2026, 18:30 Asia/Kolkata')).toBeInTheDocument()
    expect(screen.getByText('Reports', { selector: 'dt' })).toBeInTheDocument()
    expect(screen.getByText('Blocked', { selector: 'dt' })).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Yearly' }))
    expect(listAdminWorkReportHistory).toHaveBeenLastCalledWith({
      period: 'YEARLY', page: 0, size: 20,
    })

    await user.type(screen.getByLabelText('Anchor date'), '2024-12-31')
    expect(listAdminWorkReportHistory).toHaveBeenLastCalledWith({
      period: 'YEARLY', date: '2024-12-31', page: 0, size: 20,
    })

    await user.selectOptions(screen.getByRole('combobox', { name: 'Employee' }), '42')
    expect(listAdminWorkReportHistory).toHaveBeenLastCalledWith({
      period: 'YEARLY', date: '2024-12-31', employeeId: 42, page: 0, size: 20,
    })
  })

  it('shows read-only details with status pills, minutes, attendance and employee block', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.click(await screen.findByRole('button', { name: 'View' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('Finished release checklist')).toBeInTheDocument()
    expect(within(dialog).getByText('Completed')).toBeInTheDocument()
    expect(within(dialog).getByText('Blocked')).toBeInTheDocument()
    expect(within(dialog).getByText(/0h 45m/)).toBeInTheDocument()
    expect(within(dialog).getByText('All checks passed')).toBeInTheDocument()
    expect(within(dialog).getByText('Review sign-off')).toBeInTheDocument()
    expect(within(dialog).getByText('8h 37m')).toBeInTheDocument()
    expect(within(dialog).getByText('1h 00m')).toBeInTheDocument()
    expect(within(dialog).getByText(/EMP-42/)).toBeInTheDocument()
    expect(within(dialog).getByText(/Engineering/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /edit|delete|reply|export|resend|remind/i }))
      .not.toBeInTheDocument()
  })

  it('renders hostile report text escaped without raw HTML', async () => {
    vi.mocked(getAdminWorkReportHistoryDetail).mockResolvedValueOnce({
      ...detail,
      summary: '<img src=x onerror=alert(1)> hostile summary',
      items: [{ ...detail.items[0], note: '<script>alert("xss")</script>' }],
    })
    const user = userEvent.setup()
    const { container } = renderPage()

    await user.click(await screen.findByRole('button', { name: 'View' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('<img src=x onerror=alert(1)> hostile summary'))
      .toBeInTheDocument()
    expect(within(dialog).getByText('<script>alert("xss")</script>')).toBeInTheDocument()
    expect(dialog.querySelector('img')).toBeNull()
    expect(container.querySelector('script')).toBeNull()
  })

  it('shows the not-submitted tab without any reminder or action buttons', async () => {
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('tab', { name: 'Not submitted' }))
    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument()
    expect(screen.getByText('EMP-09')).toBeInTheDocument()
    expect(screen.getByText('Platform')).toBeInTheDocument()
    expect(listMissingAdminWorkReportHistory).toHaveBeenCalledWith(undefined)
    expect(screen.queryByRole('button', { name: /remind|email|send|export|edit|delete/i }))
      .not.toBeInTheDocument()
  })

  it('shows empty and error states', async () => {
    vi.mocked(listAdminWorkReportHistory).mockResolvedValueOnce({
      ...page, content: [], totalElements: 0, totalPages: 0,
      summary: { totalReports: 0, distinctEmployees: 0, completed: 0, inProgress: 0, notStarted: 0, blocked: 0 },
    })
    renderPage()
    expect(await screen.findByText('No reports in this period')).toBeInTheDocument()
    cleanup()

    vi.mocked(listAdminWorkReportHistory).mockRejectedValueOnce({
      response: { status: 500, data: { message: 'Server error' } },
    })
    renderPage()
    expect(await screen.findByText('Work Report Inbox unavailable')).toBeInTheDocument()
  })

  it('shows a 404 message when details are missing', async () => {
    vi.mocked(getAdminWorkReportHistoryDetail).mockRejectedValueOnce({
      response: { status: 404, data: { message: 'Work report not found.' } },
    })
    const user = userEvent.setup()
    renderPage()

    await user.click(await screen.findByRole('button', { name: 'View' }))
    expect(await screen.findByText('Report not found')).toBeInTheDocument()
    expect(screen.getByText('This report is not available in the stored history.'))
      .toBeInTheDocument()
  })
})
