import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { listEmployees } from '../../api/employees'
import { downloadPayrollReport, downloadPerformanceReport } from '../../api/reports'
import PayrollReports from './PayrollReports'

vi.mock('../../api/employees', () => ({
  listEmployees: vi.fn(),
}))

vi.mock('../../api/reports', () => ({
  downloadPayrollReport: vi.fn(),
  downloadPerformanceReport: vi.fn(),
}))

function employee(id: number, code: string) {
  return {
    id,
    loginId: code.toLowerCase(),
    employeeCode: code,
    email: `${code.toLowerCase()}@example.com`,
    firstName: 'Employee',
    lastName: String(id),
    department: null,
    designation: null,
    active: true,
    createdAtUtc: '2026-12-01T10:00:00',
    updatedAtUtc: '2026-12-01T10:00:00',
  }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <PayrollReports />
    </QueryClientProvider>,
  )
}

describe('payroll and performance reports', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(listEmployees).mockReturnValue(new Promise(() => {}))

    renderPage()

    expect(screen.getByText('Loading employees for reports…')).toBeInTheDocument()
  })

  it('shows an empty state when there are no active employees', async () => {
    vi.mocked(listEmployees).mockResolvedValue({
      content: [],
      page: 0,
      size: 200,
      totalElements: 0,
      totalPages: 0,
    })

    renderPage()

    expect(await screen.findByText('No active employees')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(listEmployees).mockRejectedValue(new Error('offline'))

    renderPage()

    expect(await screen.findByText('Employees unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('downloads the selected payroll and performance reports', async () => {
    const user = userEvent.setup()
    vi.mocked(listEmployees).mockResolvedValue({
      content: [employee(1, 'EMP-1'), employee(2, 'EMP-2')],
      page: 0,
      size: 200,
      totalElements: 2,
      totalPages: 1,
    })
    vi.mocked(downloadPayrollReport).mockResolvedValue({
      blob: new Blob(['payroll']),
      filename: 'payroll.xlsx',
    })
    vi.mocked(downloadPerformanceReport).mockResolvedValue({
      blob: new Blob(['performance']),
      filename: 'performance.pdf',
    })

    renderPage()

    const employeeCheckboxes = await screen.findAllByRole('checkbox')
    // The first checkbox is "All active employees".
    await user.click(employeeCheckboxes[1])
    await user.click(screen.getByRole('button', { name: 'Download payroll report' }))

    await waitFor(() =>
      expect(downloadPayrollReport).toHaveBeenCalledWith(
        expect.objectContaining({
          employeeIds: [1],
          period: 'MONTHLY',
          format: 'XLSX',
        }),
      ),
    )

    await user.selectOptions(screen.getByLabelText('Employee'), '2')
    await user.click(screen.getByRole('button', { name: 'Download performance PDF' }))

    await waitFor(() =>
      expect(downloadPerformanceReport).toHaveBeenCalledWith(2, expect.any(String), expect.any(String)),
    )
  })

  it('shows the server 400 message for the range cap', async () => {
    const user = userEvent.setup()
    vi.mocked(listEmployees).mockResolvedValue({
      content: [employee(1, 'EMP-1')],
      page: 0,
      size: 200,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(downloadPayrollReport).mockRejectedValue({
      response: {
        status: 400,
        data: { code: 'REPORT_RANGE_INVALID', message: 'The report range is limited to 92 days.' },
      },
    })

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Download payroll report' }))

    expect(await screen.findByText('The report range is limited to 92 days.')).toBeInTheDocument()
  })
})
