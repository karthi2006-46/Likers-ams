import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getMyCompletedTaskDetails,
  listMyCompletedTasks,
  type EmployeeCompletedTask,
  type EmployeeCompletedTaskDetails,
  type EmployeeCompletedTaskPage,
} from '../../api/tasks'
import { todayInputValue } from '../../lib/format'
import EmployeeCompletedTasks from './EmployeeCompletedTasks'

vi.mock('../../api/tasks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/tasks')>()
  return {
    ...actual,
    getMyCompletedTaskDetails: vi.fn(),
    listMyCompletedTasks: vi.fn(),
  }
})

const completedRow: EmployeeCompletedTask = {
  assignmentId: 901,
  taskTitle: 'Review access logs',
  description: 'Check the audit trail for the week.',
  projectName: 'AMS Security',
  priority: 'HIGH',
  dueOn: '2026-12-10',
  completedAtUtc: '2026-12-05T20:00:00',
  completedByName: 'Admin User',
  adminNote: 'Looks good',
  totalWorkedSeconds: 3600,
  archived: false,
  extensionRequests: [
    {
      status: 'APPROVED',
      reason: 'Blocked by another team',
      reviewerReason: 'Approved',
      requestedAtUtc: '2026-12-04T10:00:00',
      reviewedAtUtc: '2026-12-04T12:00:00',
    },
  ],
}

const details: EmployeeCompletedTaskDetails = {
  task: completedRow,
  comments: [{ commentText: 'Ready for review', createdAtUtc: '2026-12-05T18:00:00' }],
  timerSegments: [
    {
      startedAtUtc: '2026-12-05T17:00:00',
      endedAtUtc: '2026-12-05T18:00:00',
      durationSeconds: 3600,
    },
  ],
}

function completedPage(content: EmployeeCompletedTask[]): EmployeeCompletedTaskPage {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function renderCompleted() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <EmployeeCompletedTasks />
    </QueryClientProvider>,
  )
}

describe('employee completed history page', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(listMyCompletedTasks).mockResolvedValue(completedPage([]))
    vi.mocked(getMyCompletedTaskDetails).mockResolvedValue(details)
  })

  it('defaults to Daily with today and sends the period and date to the server', async () => {
    renderCompleted()

    expect(await screen.findByRole('button', { name: 'Daily' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    await waitFor(() =>
      expect(listMyCompletedTasks).toHaveBeenCalledWith({
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )
  })

  it.each([
    ['Weekly', 'WEEKLY'],
    ['Monthly', 'MONTHLY'],
    ['Yearly', 'YEARLY'],
  ] as const)('sends %s to the server when selected', async (label, period) => {
    const user = userEvent.setup()
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: label }))

    await waitFor(() =>
      expect(listMyCompletedTasks).toHaveBeenLastCalledWith({
        period,
        date: todayInputValue(),
      }),
    )
  })

  it('renders a completed row with title, project, priority, due date, completed on and tracked time', async () => {
    vi.mocked(listMyCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    renderCompleted()

    const row = await screen.findByRole('button', { name: /Review access logs/ })
    expect(row).toHaveTextContent('AMS Security')
    expect(row).toHaveTextContent('HIGH')
    expect(row).toHaveTextContent('Completed')
    expect(row).toHaveTextContent('1h 0m tracked')
    expect(screen.getAllByText('Completed').length).toBeGreaterThan(0)
  })

  it('opens read-only details with description, admin note, extension history, comments and timer segments', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: /Review access logs/ }))
    const dialog = await screen.findByRole('dialog')
    await waitFor(() => expect(within(dialog).getByText('Looks good')).toBeInTheDocument())
    expect(within(dialog).getByText('Check the audit trail for the week.')).toBeInTheDocument()
    expect(within(dialog).getByText('Admin User')).toBeInTheDocument()
    expect(within(dialog).getByText('Blocked by another team')).toBeInTheDocument()
    expect(within(dialog).getByText('Approved')).toBeInTheDocument()
    expect(within(dialog).getByText('Ready for review')).toBeInTheDocument()
    expect(within(dialog).getAllByText('1h 0m').length).toBeGreaterThanOrEqual(2)
    expect(getMyCompletedTaskDetails).toHaveBeenCalledWith(901)
  })

  it('has no mutating buttons in the list or details', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: /Review access logs/ }))
    const dialog = await screen.findByRole('dialog')
    await waitFor(() => expect(within(dialog).getByText('Looks good')).toBeInTheDocument())

    for (const name of [
      'Start',
      'Stop',
      'Mark as done',
      'Complete',
      'Edit',
      'Request extension',
      'Send back',
      'Assign',
      'Archive',
    ]) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument()
      expect(within(dialog).queryByRole('button', { name })).not.toBeInTheDocument()
    }
  })

  it('shows the empty state when nothing was completed in the period', async () => {
    renderCompleted()

    expect(await screen.findByText('No completed tasks in this period')).toBeInTheDocument()
  })

  it('shows a clear message when the details call returns 404', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    vi.mocked(getMyCompletedTaskDetails).mockRejectedValue({ response: { status: 404 } })
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: /Review access logs/ }))
    const dialog = await screen.findByRole('dialog')
    expect(
      await within(dialog).findByText('This completed task is not available or does not belong to you.'),
    ).toBeInTheDocument()
  })

  it('shows an error state when the list fails', async () => {
    vi.mocked(listMyCompletedTasks).mockRejectedValue(new Error('network down'))
    renderCompleted()

    expect(await screen.findByRole('alert')).toHaveTextContent('Completed tasks unavailable')
    expect(screen.queryByText('No completed tasks in this period')).not.toBeInTheDocument()
  })
})
