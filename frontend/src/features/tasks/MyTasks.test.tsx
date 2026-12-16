import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { getTodayAttendance } from '../../api/attendance'
import {
  getActiveTaskTimer,
  listAssignmentTimers,
  listMyExtensionRequests,
  listMyTaskAssignments,
  requestTaskExtension,
  type TaskAssignment,
} from '../../api/tasks'
import MyTasks from './MyTasks'

vi.mock('../../api/attendance', () => ({
  getTodayAttendance: vi.fn(),
}))

vi.mock('../../api/tasks', () => ({
  getActiveTaskTimer: vi.fn(),
  listAssignmentTimers: vi.fn(),
  listMyExtensionRequests: vi.fn(),
  listMyTaskAssignments: vi.fn(),
  requestTaskExtension: vi.fn(),
  startTaskTimer: vi.fn(),
  stopTaskTimer: vi.fn(),
  updateMyTaskStatus: vi.fn(),
}))

function task(overrides: Partial<TaskAssignment> = {}): TaskAssignment {
  return {
    id: 9,
    taskId: 3,
    taskTitleSnapshot: 'Prepare payroll inputs',
    description: null,
    projectName: 'Payroll',
    priority: 'HIGH',
    dueOn: '2026-12-01',
    employeeId: 42,
    employeeName: 'Test Employee',
    scheduledFor: '2026-12-02',
    status: 'IN_PROGRESS',
    assignedBy: 1,
    assignedAtUtc: '2026-12-01T10:00:00',
    updatedAtUtc: '2026-12-02T10:00:00',
    effectiveDueOn: '2026-12-01',
    overdue: true,
    totalWorkedSeconds: 3600,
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
      <MyTasks />
    </QueryClientProvider>,
  )
}

describe('my tasks', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(getTodayAttendance).mockResolvedValue({
      id: null,
      employeeId: 42,
      workday: '2026-12-02',
      clockInAtUtc: null,
      clockOutAtUtc: null,
      timezoneId: 'Asia/Kolkata',
      state: 'NOT_STARTED',
      workedSeconds: 0,
      breakSeconds: 0,
      breaks: [],
    })
    vi.mocked(listMyTaskAssignments).mockReturnValue(new Promise(() => {}))

    renderPage()

    expect(screen.getByText('Loading your tasks…')).toBeInTheDocument()
  })

  it('shows empty tasks and empty extensions', async () => {
    vi.mocked(getTodayAttendance).mockRejectedValue(new Error('offline'))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([]))
    vi.mocked(getActiveTaskTimer).mockResolvedValue(null)
    vi.mocked(listMyExtensionRequests).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findByText('No task assignments')).toBeInTheDocument()
    expect(await screen.findByText(/No extension requests yet/)).toBeInTheDocument()
  })

  it('shows a retryable error when tasks fail', async () => {
    vi.mocked(getTodayAttendance).mockRejectedValue(new Error('offline'))
    vi.mocked(listMyTaskAssignments).mockRejectedValue(new Error('offline'))

    renderPage()

    expect(await screen.findByText('Tasks unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('shows an overdue task and requests an extension', async () => {
    const user = userEvent.setup()
    vi.mocked(getTodayAttendance).mockRejectedValue(new Error('offline'))
    vi.mocked(listMyTaskAssignments).mockResolvedValue(page([task()]))
    vi.mocked(getActiveTaskTimer).mockResolvedValue(null)
    vi.mocked(listMyExtensionRequests).mockResolvedValue(page([]))
    vi.mocked(requestTaskExtension).mockResolvedValue({
      id: 1,
      taskAssignmentId: 9,
      employeeId: 42,
      requestedDays: 1,
      approvedDays: null,
      reason: 'Blocked by another team.',
      status: 'PENDING',
      reviewerReason: null,
      requestedAtUtc: '2026-12-02T10:00:00',
      reviewedAtUtc: null,
      effectiveDueOn: '2026-12-01',
    })
    vi.mocked(listAssignmentTimers).mockResolvedValue(page([]))

    renderPage()

    expect(await screen.findAllByText('Overdue')).not.toHaveLength(0)
    expect(screen.getByText('1h 0m')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Request extension' }))
    await user.type(screen.getByLabelText('Reason'), 'Blocked by another team.')
    await user.click(screen.getByRole('button', { name: 'Send request' }))

    expect(requestTaskExtension).toHaveBeenCalledWith(9, {
      requestedDays: 1,
      reason: 'Blocked by another team.',
    })
  })
})
