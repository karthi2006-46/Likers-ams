import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { listEmployees } from '../../api/employees'
import { assignTask, listTaskAssignments, listTasks } from '../../api/tasks'
import TaskManagement from './TaskManagement'

vi.mock('../../api/employees', () => ({
  listEmployees: vi.fn(),
}))

vi.mock('../../api/tasks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/tasks')>()
  return {
    ...actual,
    archiveTask: vi.fn(),
    assignTask: vi.fn(),
    createTask: vi.fn(),
    listTaskAssignments: vi.fn(),
    listTasks: vi.fn(),
    updateTask: vi.fn(),
  }
})

describe('admin task management', () => {
  afterEach(cleanup)

  it('assigns a selected task to an active employee on a chosen date', async () => {
    const user = userEvent.setup()
    vi.mocked(listEmployees).mockResolvedValue({
      content: [{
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
      }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(listTasks).mockResolvedValue({
      content: [{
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
      }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(listTaskAssignments).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <TaskManagement />
      </QueryClientProvider>,
    )

    await user.click(await screen.findByRole('button', { name: 'Assign to employee' }))
    await user.selectOptions(screen.getByLabelText('Employee'), '42')
    fireEvent.change(screen.getByLabelText('Scheduled for'), { target: { value: '2026-12-05' } })
    await user.click(screen.getByRole('button', { name: 'Schedule assignment' }))

    expect(assignTask).toHaveBeenCalledWith(7, { employeeId: 42, scheduledFor: '2026-12-05' })
  })
})
