import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { getTodayAttendance, type AttendanceRecord } from '../../api/attendance'
import {
  getActiveTaskTimer,
  listAssignmentTimers,
  listMyAssignmentComments,
  listMyExtensionRequests,
  listMyTaskAssignmentsFiltered,
  requestTaskExtension,
  startTaskTimer,
  stopTaskTimer,
  updateMyTaskStatus,
  type TaskAssignment,
  type TaskAssignmentPage,
  type TaskExtension,
  type TaskTimer,
} from '../../api/tasks'
import { ToastProvider } from '../../components/ui/Toast'
import { todayInputValue } from '../../lib/format'
import MyTasks from './MyTasks'

vi.mock('../../api/attendance', () => ({
  getTodayAttendance: vi.fn(),
}))

vi.mock('../../api/tasks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/tasks')>()
  return {
    ...actual,
    getActiveTaskTimer: vi.fn(),
    listAssignmentTimers: vi.fn(),
    listMyAssignmentComments: vi.fn(),
    listMyExtensionRequests: vi.fn(),
    listMyTaskAssignmentsFiltered: vi.fn(),
    requestTaskExtension: vi.fn(),
    startTaskTimer: vi.fn(),
    stopTaskTimer: vi.fn(),
    updateMyTaskStatus: vi.fn(),
  }
})

function task(overrides: Partial<TaskAssignment> = {}): TaskAssignment {
  return {
    id: 9,
    taskId: 3,
    taskTitleSnapshot: 'Prepare payroll inputs',
    description: 'Collect the inputs.',
    projectName: 'Payroll',
    priority: 'HIGH',
    dueOn: '2026-12-20',
    employeeId: 42,
    employeeName: 'Test Employee',
    scheduledFor: '2026-12-02',
    status: 'TODO',
    assignedBy: 1,
    assignedAtUtc: '2026-12-01T10:00:00',
    updatedAtUtc: '2026-12-02T10:00:00',
    effectiveDueOn: '2026-12-20',
    overdue: false,
    totalWorkedSeconds: 3600,
    completedAtUtc: null,
    completedBy: null,
    adminNote: null,
    waitingForAdmin: false,
    ...overrides,
  }
}

function assignmentPage(content: TaskAssignment[]): TaskAssignmentPage {
  return {
    content,
    page: 0,
    size: 100,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
    tabCounts: {
      inProgress: 1,
      extensionAndDue: 3,
      pending: 4,
    },
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function attendance(state: AttendanceRecord['state']): AttendanceRecord {
  return {
    id: 1,
    employeeId: 42,
    workday: '2026-12-02',
    clockInAtUtc: '2026-12-02T03:30:00',
    clockOutAtUtc: null,
    timezoneId: 'Asia/Kolkata',
    state,
    workedSeconds: 0,
    breakSeconds: 0,
    breaks: [],
  }
}

function activeTimer(assignmentId = 9): TaskTimer {
  return {
    id: 501,
    taskAssignmentId: assignmentId,
    attendanceSessionId: 701,
    startedAtUtc: '2026-12-02T10:00:00',
    endedAtUtc: null,
    endReason: null,
    endReasonLabel: null,
    durationSeconds: 600,
  }
}

const extension: TaskExtension = {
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
  effectiveDueOn: '2026-12-20',
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <ToastProvider>
        <MyTasks />
      </ToastProvider>
    </QueryClientProvider>,
  )
}

describe('my tasks', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(getTodayAttendance).mockResolvedValue(attendance('WORKING'))
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(assignmentPage([]))
    vi.mocked(getActiveTaskTimer).mockResolvedValue(null)
    vi.mocked(listMyExtensionRequests).mockResolvedValue(page([]))
    vi.mocked(listAssignmentTimers).mockResolvedValue(page([]))
    vi.mocked(listMyAssignmentComments).mockResolvedValue(page([]))
    vi.mocked(startTaskTimer).mockResolvedValue(activeTimer())
    vi.mocked(stopTaskTimer).mockResolvedValue({
      ...activeTimer(),
      endedAtUtc: '2026-12-02T10:10:00',
      endReason: 'MANUAL',
      endReasonLabel: 'Stopped manually',
    })
    vi.mocked(updateMyTaskStatus).mockResolvedValue(
      task({ status: 'DONE', waitingForAdmin: true }),
    )
    vi.mocked(requestTaskExtension).mockResolvedValue(extension)
  })

  it('defaults to the In Progress tab and the Daily period', async () => {
    renderPage()

    expect(await screen.findByRole('tab', { name: /In Progress/ })).toHaveAttribute(
      'aria-selected',
      'true',
    )
    expect(screen.getByRole('button', { name: 'Daily' })).toHaveAttribute('aria-pressed', 'true')

    await waitFor(() =>
      expect(listMyTaskAssignmentsFiltered).toHaveBeenCalledWith({
        tab: 'IN_PROGRESS',
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )
  })

  it('shows Start and Mark as done for a TODO task', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(assignmentPage([task()]))
    renderPage()

    expect(await screen.findByRole('button', { name: 'Start' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Mark as done' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Stop' })).not.toBeInTheDocument()
  })

  it('shows Stop while the In Progress task timer is running', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([task({ status: 'IN_PROGRESS' })]),
    )
    vi.mocked(getActiveTaskTimer).mockResolvedValue(activeTimer())
    renderPage()

    expect(await screen.findByRole('button', { name: 'Stop' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Start' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Mark as done' })).toBeInTheDocument()
  })

  it('shows a waiting task with details but without timer or extension actions', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([
        task({ status: 'DONE', completedAtUtc: null, waitingForAdmin: true, overdue: true }),
      ]),
    )
    renderPage()

    expect(await screen.findByText('Waiting for admin check')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Details' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Start' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Stop' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Mark as done' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Request extension' })).not.toBeInTheDocument()
  })

  it('shows a completed task as read-only', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([
        task({
          status: 'DONE',
          completedAtUtc: '2026-12-05T09:00:00',
          completedBy: 1,
          waitingForAdmin: false,
        }),
      ]),
    )
    renderPage()

    const panel = await screen.findByRole('tabpanel')
    expect(await within(panel).findByText('Completed')).toBeInTheDocument()
    expect(within(panel).queryByRole('button', { name: 'Start' })).not.toBeInTheDocument()
    expect(within(panel).queryByRole('button', { name: 'Stop' })).not.toBeInTheDocument()
    expect(within(panel).queryByRole('button', { name: 'Mark as done' })).not.toBeInTheDocument()
    expect(within(panel).queryByRole('button', { name: 'Request extension' })).not.toBeInTheDocument()
    expect(within(panel).queryByRole('button', { name: 'Timers' })).not.toBeInTheDocument()
    expect(within(panel).getByRole('button', { name: 'Details' })).toBeInTheDocument()
  })

  it('shows a sent-back task with its admin note and lets it start again', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([task({ adminNote: 'Please fix the totals.' })]),
    )
    renderPage()

    expect(await screen.findByText('Admin note: Please fix the totals.')).toBeInTheDocument()
    expect(screen.getByText('Sent back')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Start' })).toBeInTheDocument()
  })

  it('offers an extension instead of Start when the task is overdue', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([task({ status: 'IN_PROGRESS', overdue: true })]),
    )
    renderPage()

    expect(await screen.findByRole('button', { name: 'Request extension' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Start' })).not.toBeInTheDocument()
  })

  it('confirms before marking a task as done', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(assignmentPage([task()]))
    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Mark as done' }))
    const dialog = screen.getByRole('dialog')
    expect(
      within(dialog).getByText('Mark "Prepare payroll inputs" as done?'),
    ).toBeInTheDocument()

    await user.click(within(dialog).getByRole('button', { name: 'Mark as done' }))

    expect(updateMyTaskStatus).toHaveBeenCalledWith(9, 'DONE')
  })

  it('shows the server 409 message when a timer action is rejected', async () => {
    const user = userEvent.setup()
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(assignmentPage([task()]))
    vi.mocked(startTaskTimer).mockRejectedValue({
      response: {
        status: 409,
        data: {
          code: 'TASK_CONFLICT',
          message: 'A task timer cannot start during an active break.',
        },
      },
    })
    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Start' }))

    expect(
      await screen.findByText('A task timer cannot start during an active break.'),
    ).toBeInTheDocument()
  })

  it('separates waiting and completed rows in the In Progress tab', async () => {
    vi.mocked(listMyTaskAssignmentsFiltered).mockResolvedValue(
      assignmentPage([
        task({ id: 9, status: 'DONE', completedAtUtc: null, waitingForAdmin: true }),
        task({
          id: 10,
          status: 'DONE',
          completedAtUtc: '2026-12-05T09:00:00',
          completedBy: 1,
          waitingForAdmin: false,
        }),
      ]),
    )
    renderPage()

    const panel = await screen.findByRole('tabpanel')

    expect(await within(panel).findByText('Waiting for admin check')).toBeInTheDocument()
    expect(await within(panel).findByText('Completed')).toBeInTheDocument()
  })
})
