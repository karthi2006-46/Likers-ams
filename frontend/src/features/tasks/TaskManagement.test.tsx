import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { listEmployees } from '../../api/employees'
import {
  assignTask,
  completeTaskAssignment,
  listAdminAssignmentComments,
  listAdminExtensionRequests,
  listAdminTabAssignments,
  listTasks,
  sendBackTaskAssignment,
  type AdminTask,
  type AdminTaskPage,
  type TaskAssignment,
  type TaskAssignmentPage,
  type TaskExtensionPage,
} from '../../api/tasks'
import { todayInputValue } from '../../lib/format'
import TaskManagement from './TaskManagement'

vi.mock('../../api/employees', () => ({
  listEmployees: vi.fn(),
}))

vi.mock('../../api/tasks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/tasks')>()
  return {
    ...actual,
    assignTask: vi.fn(),
    completeTaskAssignment: vi.fn(),
    createTask: vi.fn(),
    listAdminAssignmentComments: vi.fn(),
    listAdminExtensionRequests: vi.fn(),
    listAdminTabAssignments: vi.fn(),
    listTasks: vi.fn(),
    sendBackTaskAssignment: vi.fn(),
    updateTask: vi.fn(),
  }
})

function adminTask(overrides: Partial<AdminTask> = {}): AdminTask {
  return {
    id: 7,
    title: 'Review access logs',
    description: null,
    projectName: 'Security',
    priority: 'HIGH',
    recurrence: 'NONE',
    startsOn: null,
    dueOn: null,
    archived: false,
    createdBy: 9,
    createdAtUtc: '2026-12-01T00:00:00',
    updatedAtUtc: '2026-12-01T00:00:00',
    assignmentId: null,
    assignedEmployeeId: null,
    assignedEmployeeName: null,
    assignedEmployeeCode: null,
    assignmentStatus: null,
    awaitingAdminCheck: false,
    completed: false,
    ...overrides,
  }
}

function adminPage(content: AdminTask[]): AdminTaskPage {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: 1 }
}

function assignmentPage(content: TaskAssignment[]): TaskAssignmentPage {
  return {
    content,
    page: 0,
    size: 100,
    totalElements: content.length,
    totalPages: content.length === 0 ? 0 : 1,
    tabCounts: { inProgress: 1, pending: 2, extensionAndDue: 3 },
  }
}

const waitingAssignment: TaskAssignment = {
  id: 901,
  taskId: 7,
  taskTitleSnapshot: 'Review access logs',
  description: null,
  projectName: 'Security',
  priority: 'HIGH',
  dueOn: '2026-12-10',
  employeeId: 42,
  employeeName: 'Ada Lovelace',
  scheduledFor: '2026-12-01',
  status: 'DONE',
  assignedBy: 9,
  assignedAtUtc: '2026-12-01T09:00:00',
  updatedAtUtc: '2026-12-05T10:00:00',
  effectiveDueOn: null,
  overdue: false,
  totalWorkedSeconds: 3600,
  completedAtUtc: null,
  completedBy: null,
  adminNote: null,
  waitingForAdmin: true,
}

const emptyExtensionPage: TaskExtensionPage = {
  content: [],
  page: 0,
  size: 100,
  totalElements: 0,
  totalPages: 0,
}

function renderTaskManagement() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <TaskManagement />
    </QueryClientProvider>,
  )
}

describe('admin task management', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(listEmployees).mockResolvedValue({
      content: [
        {
          id: 42,
          loginId: 'ada',
          employeeCode: 'EMP-42',
          email: 'ada@example.test',
          firstName: 'Ada',
          lastName: 'Lovelace',
          department: 'Engineering',
          designation: null,
          active: true,
          createdAtUtc: '2026-01-01T00:00:00',
          updatedAtUtc: '2026-01-01T00:00:00',
        },
      ],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(listTasks).mockResolvedValue(adminPage([]))
    vi.mocked(listAdminTabAssignments).mockResolvedValue(assignmentPage([]))
    vi.mocked(listAdminExtensionRequests).mockResolvedValue(emptyExtensionPage)
    vi.mocked(listAdminAssignmentComments).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(completeTaskAssignment).mockResolvedValue({
      ...waitingAssignment,
      waitingForAdmin: false,
      completedAtUtc: '2026-12-05T20:00:00',
      completedBy: 9,
    })
    vi.mocked(sendBackTaskAssignment).mockResolvedValue({
      ...waitingAssignment,
      status: 'TODO',
      waitingForAdmin: false,
    })
  })

  it('defaults to In Progress and Daily and has no task filter', async () => {
    renderTaskManagement()

    expect(await screen.findByRole('tab', { name: /In Progress/ })).toHaveAttribute(
      'aria-selected',
      'true',
    )
    expect(screen.getByRole('button', { name: 'Daily' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.queryByRole('button', { name: 'Yearly' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Task')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Show archived')).not.toBeInTheDocument()

    await waitFor(() =>
      expect(listTasks).toHaveBeenCalledWith({
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )
    await waitFor(() =>
      expect(listAdminTabAssignments).toHaveBeenCalledWith({
        tab: 'IN_PROGRESS',
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )
  })

  it('shows the assigned employee name and hides Assign once assigned', async () => {
    vi.mocked(listTasks).mockResolvedValue(
      adminPage([
        adminTask({
          assignmentId: 901,
          assignedEmployeeId: 42,
          assignedEmployeeName: 'Ada Lovelace',
          assignedEmployeeCode: 'EMP-42',
          assignmentStatus: 'TODO',
        }),
      ]),
    )
    renderTaskManagement()

    expect(await screen.findByText('Ada Lovelace')).toBeInTheDocument()
    expect(screen.getByText('EMP-42')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Assign' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Complete' })).toBeInTheDocument()
  })

  it('shows Assign for an unassigned task and assigns on selection', async () => {
    const user = userEvent.setup()
    vi.mocked(listTasks).mockResolvedValue(adminPage([adminTask()]))
    renderTaskManagement()

    await user.click(await screen.findByRole('button', { name: 'Assign' }))
    await user.selectOptions(screen.getByLabelText('Employee'), '42')
    fireEvent.change(screen.getByLabelText('Scheduled for'), { target: { value: '2026-12-05' } })
    await user.click(screen.getByRole('button', { name: 'Schedule assignment' }))

    expect(assignTask).toHaveBeenCalledWith(7, { employeeId: 42, scheduledFor: '2026-12-05' })
  })

  it('completes an assigned task through the confirmation dialog', async () => {
    const user = userEvent.setup()
    vi.mocked(listTasks).mockResolvedValue(
      adminPage([
        adminTask({
          assignmentId: 901,
          assignedEmployeeName: 'Ada Lovelace',
          assignedEmployeeCode: 'EMP-42',
          assignmentStatus: 'TODO',
        }),
      ]),
    )
    renderTaskManagement()

    await user.click(await screen.findByRole('button', { name: 'Complete' }))
    const dialog = screen.getByRole('dialog')
    expect(within(dialog).getByText('Complete "Review access logs"?')).toBeInTheDocument()

    await user.click(within(dialog).getByRole('button', { name: 'Complete task' }))

    expect(completeTaskAssignment).toHaveBeenCalledWith(901)
  })

  it('switches tabs and periods and sends them to the server', async () => {
    const user = userEvent.setup()
    renderTaskManagement()

    await user.click(await screen.findByRole('tab', { name: /Pending/ }))
    await waitFor(() =>
      expect(listAdminTabAssignments).toHaveBeenLastCalledWith({
        tab: 'PENDING',
        period: 'DAILY',
        date: todayInputValue(),
      }),
    )

    await user.click(screen.getByRole('button', { name: 'Weekly' }))
    await waitFor(() =>
      expect(listAdminTabAssignments).toHaveBeenLastCalledWith({
        tab: 'PENDING',
        period: 'WEEKLY',
        date: todayInputValue(),
      }),
    )
  })

  it('keeps Complete and Send back on waiting-for-check rows', async () => {
    vi.mocked(listAdminTabAssignments).mockResolvedValue(assignmentPage([waitingAssignment]))
    renderTaskManagement()

    expect(await screen.findByText('Waiting for your check')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Send back' })).toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: 'Complete' }).length).toBeGreaterThan(0)
  })
})
