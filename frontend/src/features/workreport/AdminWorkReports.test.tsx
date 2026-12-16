import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { listEmployees } from '../../api/employees'
import {
  adminEditWorkReport,
  listAdminWorkReports,
  type WorkReport,
} from '../../api/workReports'
import AdminWorkReports from './AdminWorkReports'

vi.mock('../../api/employees', () => ({
  listEmployees: vi.fn(),
}))

vi.mock('../../api/workReports', () => ({
  adminEditWorkReport: vi.fn(),
  listAdminWorkReports: vi.fn(),
}))

function report(overrides: Partial<WorkReport> = {}): WorkReport {
  return {
    id: 11,
    employeeId: 42,
    employeeName: 'Test Employee',
    reportDate: '2026-12-02',
    summary: 'Finished the payroll report.',
    blockers: null,
    status: 'SUBMITTED',
    submittedAtUtc: '2026-12-02T10:00:00',
    updatedAtUtc: '2026-12-02T10:00:00',
    items: [
      { id: 1, taskDescription: 'Payroll report', projectName: 'Payroll', minutesSpent: 120 },
    ],
    editable: false,
    ...overrides,
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  vi.mocked(listEmployees).mockResolvedValue({
    content: [],
    page: 0,
    size: 200,
    totalElements: 0,
    totalPages: 0,
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <AdminWorkReports />
    </QueryClientProvider>,
  )
}

describe('admin work reports', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(listAdminWorkReports).mockReturnValue(new Promise(() => {}))

    renderPage()

    expect(screen.getByText('Loading work reports…')).toBeInTheDocument()
  })

  it('shows an empty table', async () => {
    vi.mocked(listAdminWorkReports).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No reports')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(listAdminWorkReports).mockRejectedValue(new Error('offline'))

    renderPage()

    expect(await screen.findByText('Work reports unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('edits a locked report with a reason', async () => {
    const user = userEvent.setup()
    vi.mocked(listAdminWorkReports).mockResolvedValue(page([report()]))
    vi.mocked(adminEditWorkReport).mockResolvedValue(report({ summary: 'Corrected summary' }))

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Edit' }))
    const summary = screen.getByLabelText('Summary')
    await user.clear(summary)
    await user.type(summary, 'Corrected summary')
    await user.type(screen.getByLabelText('Reason'), 'Employee asked for a typo fix')
    await user.click(screen.getByRole('button', { name: 'Save with reason' }))

    await waitFor(() =>
      expect(adminEditWorkReport).toHaveBeenCalledWith(
        11,
        expect.objectContaining({ summary: 'Corrected summary' }),
        'Employee asked for a typo fix',
      ),
    )
  })
})
