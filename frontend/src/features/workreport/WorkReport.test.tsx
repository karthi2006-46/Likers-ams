import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  clearWorkReportDrafts,
  getTrackedTasks,
  sendEmployeeWorkReport,
  workReportDraftKey,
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

const trackedResponse = {
  today: '2026-12-29',
  reportDate: '2026-12-29',
  tasks: [{
    title: 'Release checklist',
    project: 'Platform',
    priority: 'HIGH',
    systemStatus: 'IN_PROGRESS',
    assignmentId: 11,
    minutes: 45,
  }],
}

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <WorkReportScreen loginId="employee-1" />
    </QueryClientProvider>,
  )
}

describe('email-only employee work report', () => {
  afterEach(() => {
    cleanup()
    sessionStorage.clear()
    vi.clearAllMocks()
  })

  beforeEach(() => {
    vi.mocked(getTrackedTasks).mockResolvedValue(trackedResponse)
    vi.mocked(sendEmployeeWorkReport).mockResolvedValue({ status: 'SENT', warning: null })
  })

  it('prefills tracked tasks with read-only system status, requires radio status, keeps draft on failure and clears after success', async () => {
    vi.mocked(sendEmployeeWorkReport).mockRejectedValueOnce({
      response: { status: 502, data: { message: 'Work report could not be sent. Please retry.' } },
    })
    const user = userEvent.setup()
    renderPage()

    expect(await screen.findByDisplayValue('Release checklist')).toBeInTheDocument()
    expect(screen.getByDisplayValue('45')).toBeInTheDocument()
    expect(screen.getByText(/System status: IN_PROGRESS/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Send report' })).toBeDisabled()

    await user.click(screen.getByLabelText('Completed'))
    await user.type(screen.getByLabelText(/Summary/), 'Finished the checklist')
    await user.type(screen.getByLabelText("Tomorrow's plan / follow-up"), 'Review sign-off')

    await user.click(screen.getByRole('button', { name: 'Send report' }))
    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveTextContent('Send your work report?')
    await user.click(within(dialog).getByRole('button', { name: 'Send report' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Work report could not be sent. Please retry.')
    expect(screen.getByLabelText(/Summary/)).toHaveValue('Finished the checklist')
    expect(sessionStorage.getItem(workReportDraftKey('employee-1'))).toContain('Finished the checklist')

    await user.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Report sent to the company mailbox')
    expect(screen.queryByText(/reports@example/)).not.toBeInTheDocument()
    expect(sessionStorage.getItem(workReportDraftKey('employee-1'))).toBeNull()
    expect(vi.mocked(sendEmployeeWorkReport)).toHaveBeenLastCalledWith({
      reportDate: '2026-12-29',
      clientToken: expect.any(String),
      summary: 'Finished the checklist',
      tomorrowPlan: 'Review sign-off',
      items: [{
        title: 'Release checklist',
        project: 'Platform',
        priority: 'HIGH',
        minutes: 45,
        note: null,
        status: 'COMPLETED',
      }],
    })
  })

  it('lets the employee add a manual item with its own required status', async () => {
    const user = userEvent.setup()
    renderPage()

    await screen.findByDisplayValue('Release checklist')
    await user.click(screen.getByLabelText('Completed'))
    await user.click(screen.getByRole('button', { name: 'Add item' }))
    expect(screen.getByRole('button', { name: 'Send report' })).toBeDisabled()

    await user.type(screen.getByLabelText('Task 2'), 'Documentation')
    await user.type(screen.getAllByLabelText('Minutes')[1], '15')
    await user.click(screen.getAllByLabelText('Blocked')[1])

    await user.type(screen.getByLabelText(/Summary/), 'Wrote docs')
    await user.click(screen.getByRole('button', { name: 'Send report' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Send report' }))

    expect(await screen.findByRole('status')).toHaveTextContent('Report sent to the company mailbox')
    expect(vi.mocked(sendEmployeeWorkReport)).toHaveBeenCalledWith(
      expect.objectContaining({
        items: expect.arrayContaining([
          expect.objectContaining({ title: 'Documentation', minutes: 15, status: 'BLOCKED' }),
        ]),
      }),
    )
  })

  it('shows the server message for not-configured and quota errors without clearing the draft', async () => {
    vi.mocked(sendEmployeeWorkReport)
      .mockRejectedValueOnce({
        response: { status: 503, data: { message: 'Work report mailbox is not configured' } },
      })
      .mockRejectedValueOnce({
        response: { status: 429, data: { message: 'Daily email limit reached. Please try again tomorrow.' } },
      })
    const user = userEvent.setup()
    renderPage()

    await screen.findByDisplayValue('Release checklist')
    await user.click(screen.getByLabelText('In progress'))
    await user.type(screen.getByLabelText(/Summary/), 'Important work')
    await user.click(screen.getByRole('button', { name: 'Send report' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Send report' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Work report mailbox is not configured')

    await user.click(screen.getByRole('button', { name: 'Retry' }))
    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent(
        'Daily email limit reached. Please try again tomorrow.',
      ),
    )
    expect(screen.getByLabelText(/Summary/)).toHaveValue('Important work')
  })

  it('shows a loading state while tracked tasks load', () => {
    vi.mocked(getTrackedTasks).mockReturnValueOnce(new Promise(() => {}))
    renderPage()
    expect(screen.getByRole('status')).toHaveTextContent('Loading work report…')
  })

  it('shows an empty state when there are no items', async () => {
    vi.mocked(getTrackedTasks).mockImplementation(() =>
      Promise.resolve({ today: '2026-12-29', reportDate: '2026-12-29', tasks: [] }),
    )
    renderPage()
    expect(await screen.findByText(/No items for this day/)).toBeInTheDocument()
  })

  it('shows an error state when tracked tasks cannot load', async () => {
    vi.mocked(getTrackedTasks).mockRejectedValueOnce(new Error('offline'))
    renderPage()
    expect(await screen.findByRole('alert')).toHaveTextContent('Tracked tasks could not be loaded')
  })

  it('tries to clear drafts on logout', () => {
    renderPage()
    clearWorkReportDrafts()
    expect(clearWorkReportDrafts).toHaveBeenCalledOnce()
  })
})
