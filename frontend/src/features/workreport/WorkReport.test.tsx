import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  getTodayWorkReport,
  listMyWorkReports,
  saveTodayWorkReport,
  submitTodayWorkReport,
  type WorkReport,
} from '../../api/workReports'
import WorkReportScreen from './WorkReport'

vi.mock('../../api/workReports', () => ({
  getTodayWorkReport: vi.fn(),
  listMyWorkReports: vi.fn(),
  saveTodayWorkReport: vi.fn(),
  submitTodayWorkReport: vi.fn(),
}))

function report(overrides: Partial<WorkReport> = {}): WorkReport {
  return {
    id: 11,
    employeeId: 42,
    employeeName: 'Test Employee',
    reportDate: '2026-12-02',
    summary: 'Finished the payroll report.',
    blockers: null,
    status: 'DRAFT',
    submittedAtUtc: null,
    updatedAtUtc: '2026-12-02T10:00:00',
    items: [
      {
        id: 1,
        taskDescription: 'Payroll report',
        projectName: 'Payroll',
        minutesSpent: 120,
      },
    ],
    editable: true,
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
      <WorkReportScreen />
    </QueryClientProvider>,
  )
}

describe('work report', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(getTodayWorkReport).mockReturnValue(new Promise(() => {}))
    vi.mocked(listMyWorkReports).mockResolvedValue(page([]))

    renderPage()

    expect(screen.getByText('Loading today’s work report…')).toBeInTheDocument()
  })

  it('shows an empty draft and empty history', async () => {
    vi.mocked(getTodayWorkReport).mockResolvedValue(
      report({
        id: null,
        summary: null,
        items: [],
        updatedAtUtc: null,
      }),
    )
    vi.mocked(listMyWorkReports).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No reports yet')).toBeInTheDocument()
    expect(screen.getByLabelText('Summary')).toHaveValue('')
  })

  it('shows a retryable error', async () => {
    vi.mocked(getTodayWorkReport).mockRejectedValue(new Error('offline'))
    vi.mocked(listMyWorkReports).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('Work report unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('autosaves a draft and submits it', async () => {
    const user = userEvent.setup()
    vi.mocked(getTodayWorkReport).mockResolvedValue(report())
    vi.mocked(listMyWorkReports).mockResolvedValue(page([report()]))
    vi.mocked(saveTodayWorkReport).mockResolvedValue(report({ summary: 'Updated summary' }))
    vi.mocked(submitTodayWorkReport).mockResolvedValue(
      report({ status: 'SUBMITTED', editable: false }),
    )

    renderPage()

    const summary = await screen.findByLabelText('Summary')
    await user.clear(summary)
    await user.type(summary, 'Updated summary')

    await waitFor(
      () =>
        expect(saveTodayWorkReport).toHaveBeenCalledWith(
          expect.objectContaining({ summary: 'Updated summary' }),
        ),
      { timeout: 3000 },
    )
    await screen.findByText('Saved')

    await user.click(screen.getByRole('button', { name: 'Submit report' }))

    expect(submitTodayWorkReport).toHaveBeenCalled()
  })
})
