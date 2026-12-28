import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  listAdminAssignmentComments,
  listCompletedTasks,
  type CompletedTask,
  type CompletedTaskPage,
} from '../../api/tasks'
import { todayInputValue } from '../../lib/format'
import CompletedTasks from './CompletedTasks'

vi.mock('../../api/tasks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/tasks')>()
  return {
    ...actual,
    listAdminAssignmentComments: vi.fn(),
    listCompletedTasks: vi.fn(),
  }
})

const completedRow: CompletedTask = {
  assignmentId: 901,
  taskId: 7,
  taskTitleSnapshot: 'Review access logs',
  archived: false,
  assignedEmployeeId: 42,
  assignedEmployeeName: 'Ada Lovelace',
  assignedEmployeeCode: 'EMP-42',
  dueOn: '2026-12-10',
  effectiveDueOn: '2026-12-12',
  completedAtUtc: '2026-12-05T20:00:00',
  completedBy: 9,
  completedByName: 'Admin User',
  totalWorkedSeconds: 3600,
  adminNote: 'Looks good',
  extensionRequests: [
    {
      id: 55,
      status: 'APPROVED',
      reason: 'Blocked by another team',
      reviewerReason: 'Approved',
      requestedAtUtc: '2026-12-04T10:00:00',
      reviewedAtUtc: '2026-12-04T12:00:00',
    },
  ],
}

function completedPage(content: CompletedTask[]): CompletedTaskPage {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function renderCompleted() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <CompletedTasks />
    </QueryClientProvider>,
  )
}

describe('admin completed page', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(listCompletedTasks).mockResolvedValue(completedPage([]))
    vi.mocked(listAdminAssignmentComments).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
  })

  it('defaults to Daily and offers Yearly only here', async () => {
    renderCompleted()

    expect(await screen.findByRole('button', { name: 'Daily' })).toHaveAttribute(
      'aria-pressed',
      'true',
    )
    expect(screen.getByRole('button', { name: 'Yearly' })).toBeInTheDocument()

    await waitFor(() =>
      expect(listCompletedTasks).toHaveBeenCalledWith({
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )
  })

  it('sends Yearly to the server when selected', async () => {
    const user = userEvent.setup()
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: 'Yearly' }))

    await waitFor(() =>
      expect(listCompletedTasks).toHaveBeenLastCalledWith({
        period: 'YEARLY',
        date: todayInputValue(),
      }),
    )
  })

  it('has no mutating buttons and shows only the Completed status badge', async () => {
    vi.mocked(listCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    renderCompleted()

    expect(await screen.findByText('Review access logs')).toBeInTheDocument()
    expect(screen.getAllByText('Completed').length).toBeGreaterThan(0)
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Complete' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send back' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Assign' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Archive/ })).not.toBeInTheDocument()
  })

  it('opens a read-only details view with extension history and comments', async () => {
    const user = userEvent.setup()
    vi.mocked(listCompletedTasks).mockResolvedValue(completedPage([completedRow]))
    renderCompleted()

    await user.click(await screen.findByRole('button', { name: 'Details' }))
    const dialog = screen.getByRole('dialog')
    expect(
      within(dialog).getByText('Blocked by another team'),
    ).toBeInTheDocument()
    expect(within(dialog).getByText('Admin User')).toBeInTheDocument()
    expect(within(dialog).queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument()
    expect(within(dialog).queryByRole('button', { name: 'Complete' })).not.toBeInTheDocument()
  })
})
