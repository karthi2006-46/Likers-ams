import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import {
  clockIn,
  getAttendanceHistory,
  getTeamAttendance,
  getTodayAttendance,
  listAdminCorrections,
} from './api/attendance'
import { changePassword, currentUser, getCsrfToken, login, logout } from './api/auth'
import { clearWorkReportDrafts, getTrackedTasks, workReportDraftKey } from './api/workReports'
import { listEmployees } from './api/employees'
import { listHolidays } from './api/holidays'
import {
  getUnreadNotificationCount,
  listNotificationPreferences,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreference,
} from './api/notifications'
import { listSchedules } from './api/schedules'
import {
  getActiveTaskTimer,
  listAdminExtensionRequests,
  listAssignmentTimers,
  listMyCompletedTasks,
  listMyExtensionRequests,
  listMyTaskAssignments,
  listOverdueTaskAssignments,
  stopTaskTimer,
} from './api/tasks'

vi.mock('./api/attendance', () => ({
  clockIn: vi.fn(),
  clockOut: vi.fn(),
  endBreak: vi.fn(),
  getAttendanceHistory: vi.fn(),
  getTeamAttendance: vi.fn(),
  getTodayAttendance: vi.fn(),
  listAdminCorrections: vi.fn(),
  startBreak: vi.fn(),
}))

vi.mock('./api/auth', () => ({
  changePassword: vi.fn(),
  currentUser: vi.fn(),
  getCsrfToken: vi.fn(),
  login: vi.fn(),
  logout: vi.fn(),
}))

vi.mock('./api/employees', () => ({
  createEmployee: vi.fn(),
  listEmployees: vi.fn(),
  setEmployeeActive: vi.fn(),
  updateEmployee: vi.fn(),
}))

vi.mock('./api/adminWorkReportHistory', () => ({
  getAdminWorkReportHistoryDetail: vi.fn(),
  listAdminWorkReportHistory: vi.fn(),
  listMissingAdminWorkReportHistory: vi.fn(),
}))

vi.mock('./api/workReports', () => ({
  clearWorkReportDrafts: vi.fn(() => {
    Object.keys(sessionStorage)
      .filter((key) => key.startsWith('ams:work-report-draft:'))
      .forEach((key) => sessionStorage.removeItem(key))
  }),
  getTrackedTasks: vi.fn(),
  getWorkReportHistory: vi.fn(),
  getWorkReportHistoryDetail: vi.fn(),
  sendEmployeeWorkReport: vi.fn(),
  workReportDraftKey: (loginId: string) => `ams:work-report-draft:${loginId}`,
}))

vi.mock('./api/schedules', () => ({
  assignSchedule: vi.fn(),
  closeScheduleAssignment: vi.fn(),
  createSchedule: vi.fn(),
  listScheduleAssignments: vi.fn(),
  listSchedules: vi.fn(),
  setScheduleActive: vi.fn(),
  updateSchedule: vi.fn(),
}))

vi.mock('./api/holidays', () => ({
  createHoliday: vi.fn(),
  listHolidays: vi.fn(),
  setHolidayActive: vi.fn(),
  updateHoliday: vi.fn(),
}))

vi.mock('./api/tasks', () => ({
  getActiveTaskTimer: vi.fn(),
  getMyCompletedTaskDetails: vi.fn(),
  listAdminExtensionRequests: vi.fn(),
  listAssignmentTimers: vi.fn(),
  listMyCompletedTasks: vi.fn(),
  listMyExtensionRequests: vi.fn(),
  listMyTaskAssignments: vi.fn(),
  listOverdueTaskAssignments: vi.fn(),
  requestTaskExtension: vi.fn(),
  startTaskTimer: vi.fn(),
  stopTaskTimer: vi.fn(),
  updateMyTaskStatus: vi.fn(),
}))

vi.mock('./api/notifications', () => ({
  getUnreadNotificationCount: vi.fn(),
  listNotificationPreferences: vi.fn(),
  listNotifications: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  markNotificationRead: vi.fn(),
  updateNotificationPreference: vi.fn(),
}))

const unauthorized = { response: { status: 401 } }
const notStartedAttendance = {
  id: null,
  employeeId: 42,
  workday: '2026-12-05',
  clockInAtUtc: null,
  clockOutAtUtc: null,
  timezoneId: 'Asia/Kolkata',
  state: 'NOT_STARTED' as const,
  workedSeconds: 0,
  breakSeconds: 0,
  breaks: [],
}

function renderApp(initialPath = '/') {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialPath]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('authentication flow', () => {
  afterEach(cleanup)

  beforeEach(() => {
    vi.mocked(changePassword).mockResolvedValue(undefined)
    vi.mocked(currentUser).mockRejectedValue(unauthorized)
    vi.mocked(getCsrfToken).mockResolvedValue(undefined)
    vi.mocked(listEmployees).mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listSchedules).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listHolidays).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listNotifications).mockResolvedValue({
      content: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    vi.mocked(listNotificationPreferences).mockResolvedValue([])
    vi.mocked(markAllNotificationsRead).mockResolvedValue(0)
    vi.mocked(updateNotificationPreference).mockResolvedValue({
      category: 'TASK',
      channel: 'IN_APP',
      enabled: true,
      critical: false,
    })
    vi.mocked(markNotificationRead).mockResolvedValue({
      id: 1,
      category: 'LEAVE_SCHEDULED',
      title: 'Leave scheduled',
      message: 'Your leave is scheduled.',
      createdAtUtc: '2026-12-05T10:00:00',
      readAtUtc: '2026-12-05T11:00:00',
    })
    vi.mocked(getAttendanceHistory).mockResolvedValue({
      content: [],
      page: 0,
      size: 31,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listAdminCorrections).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listAdminExtensionRequests).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listOverdueTaskAssignments).mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(getTeamAttendance).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(getTodayAttendance).mockResolvedValue(notStartedAttendance)
    vi.mocked(clockIn).mockResolvedValue({ ...notStartedAttendance, id: 701, state: 'WORKING' })
    vi.mocked(getActiveTaskTimer).mockResolvedValue(null)
    vi.mocked(listMyTaskAssignments).mockResolvedValue({
      content: [],
      page: 0,
      size: 100,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listMyExtensionRequests).mockResolvedValue({
      content: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(listAssignmentTimers).mockResolvedValue({
      content: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
    })
    vi.mocked(login).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    vi.mocked(logout).mockResolvedValue(undefined)
  })

  it('offers explicit login credentials without starting attendance', async () => {
    renderApp()

    expect(await screen.findByRole('heading', { name: 'Sign in to Likers AMS' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Login ID' })).toBeInTheDocument()
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password')
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument()
    expect(screen.getAllByText('Your attendance starts automatically when you log in')).toHaveLength(2)
    expect(screen.queryByRole('button', { name: /clock in/i })).not.toBeInTheDocument()
  })

  it('signs in and keeps attendance separate', async () => {
    const user = userEvent.setup()
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'employee-1')
    await user.type(screen.getByLabelText('Password'), 'correct-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Employee dashboard' })).toBeInTheDocument()
    expect(screen.getByText('Attendance has not started.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument()
    expect(clockIn).not.toHaveBeenCalled()
    expect(screen.queryByRole('link', { name: 'Employees' })).not.toBeInTheDocument()
    expect(login).toHaveBeenCalledWith({ loginId: 'employee-1', password: 'correct-password' })
  })

  it('starts attendance only after the employee explicitly chooses Clock in', async () => {
    const user = userEvent.setup()
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'employee-1')
    await user.type(screen.getByLabelText('Password'), 'correct-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Employee dashboard' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await waitFor(() => expect(clockIn).toHaveBeenCalledOnce())
  })

  it('lets an employee stop an active timer even when its task is outside the visible assignment page', async () => {
      const user = userEvent.setup({ delay: 0 })
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    vi.mocked(getTodayAttendance).mockResolvedValue({ ...notStartedAttendance, state: 'WORKING' })
    vi.mocked(getActiveTaskTimer).mockResolvedValue({
      id: 44,
      taskAssignmentId: 999,
      attendanceSessionId: 701,
      startedAtUtc: '2026-12-05T05:00:00',
      endedAtUtc: null,
      endReason: null,
      endReasonLabel: null,
      durationSeconds: 1800,
    })
    renderApp()

    await user.click(await screen.findByRole('link', { name: 'My tasks' }))
    await user.click(
      await screen.findByRole('button', { name: 'Stop active timer' }, { timeout: 5000 }),
    )

    expect(stopTaskTimer).toHaveBeenCalledWith(44)
  })

  it('lets Admin users open employee management after sign-in', async () => {
    const user = userEvent.setup()
    vi.mocked(login).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'admin-1')
    await user.type(screen.getByLabelText('Password'), 'correct-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await user.click(await screen.findByRole('link', { name: 'Employees' }))

    expect(await screen.findByRole('heading', { name: 'Employee management' }, { timeout: 5000 })).toBeInTheDocument()
    expect(listEmployees).toHaveBeenCalledOnce()
  })

  it('does not let an Admin open the employee Completed route', async () => {
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp('/my-tasks/completed')

    expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument()
    expect(listMyCompletedTasks).not.toHaveBeenCalled()
    expect(screen.queryByText('No completed tasks in this period')).not.toBeInTheDocument()
  })

  it('does not let an Admin open the employee Work report route', async () => {
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp('/work-report')

    expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument()
    expect(getTrackedTasks).not.toHaveBeenCalled()
  })

  it('lets an Admin open the Work Report Inbox with its distinct sidebar label', async () => {
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp('/work-report-inbox')

    expect(await screen.findByRole('heading', { name: 'Work Report Inbox' }, { timeout: 5000 }))
      .toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Work Report Inbox' })).toHaveAttribute(
      'href', '/work-report-inbox',
    )
    expect(screen.queryByRole('link', { name: 'Work reports' })).not.toBeInTheDocument()
  })

  it('no longer exposes the removed legacy work reports route', async () => {
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp('/work-reports/admin')

    expect(await screen.findByRole('heading', { name: 'Admin dashboard' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Work reports' })).not.toBeInTheDocument()
  })

  it('redirects an employee away from the Work Report Inbox and hides its sidebar item', async () => {
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    renderApp('/work-report-inbox')

    expect(await screen.findByRole('heading', { name: 'Employee dashboard' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Work Report Inbox' })).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Work Report Inbox' })).not.toBeInTheDocument()
  })

  it('clears the work report draft on sign out', async () => {
    const user = userEvent.setup()
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    vi.mocked(logout).mockResolvedValue(undefined)
    sessionStorage.setItem(workReportDraftKey('employee-1'), '{"summary":"draft"}')
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Sign out' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Sign out' }))

    expect(clearWorkReportDrafts).toHaveBeenCalled()
    expect(sessionStorage.getItem(workReportDraftKey('employee-1'))).toBeNull()
  })

  it('offers schedule and holiday management to Admin users', async () => {
    const user = userEvent.setup()
    vi.mocked(login).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: false,
    })
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'admin-1')
    await user.type(screen.getByLabelText('Password'), 'correct-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    await user.click(await screen.findByRole('link', { name: 'Schedules & holidays' }))
    expect(await screen.findByRole('heading', { name: 'Schedules and holidays' }, { timeout: 5000 })).toBeInTheDocument()
    await waitFor(() => {
      expect(listSchedules).toHaveBeenCalledOnce()
      expect(listHolidays).toHaveBeenCalledOnce()
    })
  })

  it('requires a temporary password to be changed before other workspace access', async () => {
    const user = userEvent.setup()
    vi.mocked(login).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: true,
    })
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'admin-1')
    await user.type(screen.getByLabelText('Password'), 'temporary-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Change your temporary password' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /clock in/i })).not.toBeInTheDocument()
    await user.type(screen.getByLabelText('Current password'), 'temporary-password')
    await user.type(screen.getByLabelText('New password'), 'new-long-passphrase')
    await user.type(screen.getByLabelText('Confirm new password'), 'new-long-passphrase')
    await user.click(screen.getByRole('button', { name: 'Change password' }))

    await waitFor(() => expect(changePassword).toHaveBeenCalledWith({
      currentPassword: 'temporary-password',
      newPassword: 'new-long-passphrase',
    }))
    expect(await screen.findByRole('heading', { name: 'Sign in to Likers AMS' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Password changed. Sign in with your new password.')
  })

  it('logs out without exposing attendance actions', async () => {
    const user = userEvent.setup()
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Sign out' }))
    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveTextContent(
      "Today's work is completed. Signing out will close your attendance for today. Do you want to sign out?",
    )
    expect(logout).not.toHaveBeenCalled()
    await user.click(within(dialog).getByRole('button', { name: 'Sign out' }))

    expect(logout).toHaveBeenCalledOnce()
    expect(await screen.findByRole('heading', { name: 'Sign in to Likers AMS' })).toBeInTheDocument()
  })

  it('does not call sign out when the dialog is cancelled', async () => {
    const user = userEvent.setup()
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Sign out' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }))

    expect(logout).not.toHaveBeenCalled()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('clears the local session when sign-out discovers an expired server session', async () => {    const user = userEvent.setup()
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    vi.mocked(logout).mockRejectedValue({
      response: { status: 401, data: { code: 'UNAUTHENTICATED' } },
    })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Sign out' }))
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Sign out' }))

    expect(await screen.findByRole('heading', { name: 'Sign in to Likers AMS' })).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Your session expired. Sign in again.')
  })

  it('keeps the user signed in when sign-out is blocked by an active break', async () => {
    const user = userEvent.setup()
    vi.mocked(currentUser).mockResolvedValue({
      loginId: 'employee-1',
      role: 'EMPLOYEE',
      mustChangePassword: false,
    })
    vi.mocked(logout).mockRejectedValue({
      response: {
        status: 409,
        data: {
          code: 'ATTENDANCE_CONFLICT',
          message: 'End the active break before Clock Out.',
        },
      },
    })
    renderApp()

    await user.click(await screen.findByRole('button', { name: 'Sign out' }))
    const dialog = screen.getByRole('dialog')
    await user.click(within(dialog).getByRole('button', { name: 'Sign out' }))

    expect(within(dialog).getByRole('alert')).toHaveTextContent(
      'End the active break before Clock Out.',
    )
    expect(screen.queryByRole('heading', { name: 'Sign in to Likers AMS' })).not.toBeInTheDocument()
  })

  it('keeps password change available when the current password is rejected', async () => {
    const user = userEvent.setup()
    vi.mocked(login).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: true,
    })
    vi.mocked(changePassword).mockRejectedValue({
      response: {
        status: 401,
        data: { code: 'AUTHENTICATION_FAILED', message: 'Current password is incorrect.' },
      },
    })
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'admin-1')
    await user.type(screen.getByLabelText('Password'), 'temporary-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await user.type(await screen.findByLabelText('Current password'), 'wrong-current')
    await user.type(screen.getByLabelText('New password'), 'new-long-passphrase')
    await user.type(screen.getByLabelText('Confirm new password'), 'new-long-passphrase')
    await user.click(screen.getByRole('button', { name: 'Change password' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Current password is incorrect.')
    expect(screen.getByRole('heading', { name: 'Change your temporary password' })).toBeInTheDocument()
  })

  it('rejects a password that exceeds the BCrypt UTF-8 byte limit', async () => {
    const user = userEvent.setup()
    vi.mocked(login).mockResolvedValue({
      loginId: 'admin-1',
      role: 'ADMIN',
      mustChangePassword: true,
    })
    renderApp()

    await user.type(await screen.findByRole('textbox', { name: 'Login ID' }), 'admin-1')
    await user.type(screen.getByLabelText('Password'), 'temporary-password')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await user.type(await screen.findByLabelText('Current password'), 'temporary-password')
    await user.type(screen.getByLabelText('New password'), 'é'.repeat(37))
    await user.type(screen.getByLabelText('Confirm new password'), 'é'.repeat(37))
    await user.click(screen.getByRole('button', { name: 'Change password' }))

    expect(await screen.findByText('Use a password of no more than 72 UTF-8 bytes.')).toBeInTheDocument()
    expect(changePassword).not.toHaveBeenCalled()
  })
})

