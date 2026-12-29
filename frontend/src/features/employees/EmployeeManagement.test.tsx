import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import EmployeeManagement from './EmployeeManagement'
import { createEmployee, getWelcomeEmailStatus, listEmployees } from '../../api/employees'

vi.mock('../../api/employees', () => ({
  createEmployee: vi.fn(),
  getWelcomeEmailStatus: vi.fn(),
  listEmployees: vi.fn(),
  setEmployeeActive: vi.fn(),
  updateEmployee: vi.fn(),
}))

const employeePage = {
  content: [{
    id: 42,
    loginId: 'employee-1',
    employeeCode: 'EMP-1',
    email: 'employee@example.test',
    firstName: 'Test',
    lastName: 'Employee',
    department: 'Engineering',
    designation: 'Developer',
    active: true,
    createdAtUtc: '2026-12-05T10:00:00',
    updatedAtUtc: '2026-12-05T10:00:00',
  }],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
}

describe('employee management', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.mocked(listEmployees).mockResolvedValue(employeePage)
    vi.mocked(createEmployee).mockResolvedValue(employeePage.content[0])
    vi.mocked(getWelcomeEmailStatus).mockResolvedValue({ status: 'SENT', message: null })
  })

  it('loads employee records and lets an admin create an employee with a temporary password', async () => {
    const user = userEvent.setup()
    render(<EmployeeManagement onBack={() => undefined} />)

    expect(await screen.findByRole('heading', { name: 'Employee management' })).toBeInTheDocument()
    expect(await screen.findByText('EMP-1')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Add employee' }))

    await user.type(screen.getByLabelText('Login ID'), 'employee-2')
    await user.type(screen.getByLabelText('Employee code'), 'EMP-2')
    await user.type(screen.getByLabelText('Email'), 'employee2@example.test')
    await user.type(screen.getByLabelText('First name'), 'Second')
    await user.type(screen.getByLabelText('Last name'), 'Employee')
    await user.type(screen.getByLabelText('Department'), 'Engineering')
    await user.type(screen.getByLabelText('Designation'), 'Analyst')
    await user.type(screen.getByLabelText('Initial temporary password'), 'temporary-passphrase')
    await user.click(screen.getByRole('button', { name: 'Create employee' }))

    await waitFor(() => expect(createEmployee).toHaveBeenCalledWith({
      loginId: 'employee-2',
      employeeCode: 'EMP-2',
      email: 'employee2@example.test',
      firstName: 'Second',
      lastName: 'Employee',
      department: 'Engineering',
      designation: 'Analyst',
      initialPassword: 'temporary-passphrase',
    }))
    expect(await screen.findByRole('status')).toHaveTextContent(
      'Employee created. The employee must change the temporary password at first sign-in.',
    )
  })

  it('shows the password-free admin notice when the welcome email could not be sent', async () => {
    vi.mocked(getWelcomeEmailStatus).mockResolvedValue({
      status: 'FAILED',
      message:
        'Employee created, welcome email could not be sent. Share the password you set with the employee manually.',
    })
    const user = userEvent.setup()
    render(<EmployeeManagement onBack={() => undefined} />)

    await screen.findByText('EMP-1')
    await user.click(screen.getByRole('button', { name: 'Add employee' }))
    await user.type(screen.getByLabelText('Login ID'), 'employee-2')
    await user.type(screen.getByLabelText('Employee code'), 'EMP-2')
    await user.type(screen.getByLabelText('Email'), 'employee2@example.test')
    await user.type(screen.getByLabelText('First name'), 'Second')
    await user.type(screen.getByLabelText('Last name'), 'Employee')
    await user.type(screen.getByLabelText('Initial temporary password'), 'temporary-passphrase')
    await user.click(screen.getByRole('button', { name: 'Create employee' }))

    const status = await screen.findByRole('status')
    await waitFor(() => expect(status).toHaveTextContent(
      'Employee created, welcome email could not be sent. Share the password you set with the employee manually.',
    ))
    expect(status).not.toHaveTextContent('temporary-passphrase')
  })

  it('shows a recoverable error when employee records cannot be loaded', async () => {
    vi.mocked(listEmployees).mockRejectedValueOnce(new Error('offline'))
    render(<EmployeeManagement onBack={() => undefined} />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Employees could not be loaded.')
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })
})
