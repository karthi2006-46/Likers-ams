import { Suspense, lazy, useEffect, useState } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import {
  changePassword,
  currentUser,
  getCsrfToken,
  login,
  logout,
  type AuthenticatedUser,
} from './api/auth'
import { clearWorkReportDrafts } from './api/workReports'
import { ApplicationLayout } from './components/layout/ApplicationLayout'
import { PageLoading } from './components/ui/States'
import { ToastProvider } from './components/ui/Toast'
import { LoginPage, type LoginValues } from './features/auth/LoginPage'
import {
  PasswordChangePage,
  type PasswordChangeValues,
} from './features/auth/PasswordChangePage'
import { AdminDashboard } from './features/dashboard/AdminDashboard'
import { EmployeeDashboard } from './features/dashboard/EmployeeDashboard'
import { isSessionExpired, isUnauthorized, responseMessage } from './lib/errors'

const TeamAttendance = lazy(() => import('./features/attendance/TeamAttendance'))
const MyAttendance = lazy(() => import('./features/attendance/MyAttendance'))
const MyHours = lazy(() => import('./features/attendance/MyHours'))
const MyTasks = lazy(() => import('./features/tasks/MyTasks'))
const EmployeeCompletedTasks = lazy(() => import('./features/tasks/EmployeeCompletedTasks'))
const WorkReport = lazy(() => import('./features/workreport/WorkReport'))
const EmployeeManagement = lazy(() => import('./features/employees/EmployeeManagement'))
const ScheduleManagement = lazy(() => import('./features/schedules/ScheduleManagement'))
const LeaveManagement = lazy(() => import('./features/leave/LeaveManagement'))
const TaskManagement = lazy(() => import('./features/tasks/TaskManagement'))
const CompletedTasks = lazy(() => import('./features/tasks/CompletedTasks'))
const AttendanceReports = lazy(() => import('./features/reports/AttendanceReports'))
const PayrollReports = lazy(() => import('./features/reports/PayrollReports'))
const Approvals = lazy(() => import('./features/approvals/Approvals'))
const AdminWorkReportInbox = lazy(() => import('./features/workreport/AdminWorkReportInbox'))
const BusinessSettings = lazy(() => import('./features/settings/BusinessSettings'))
const Notifications = lazy(() => import('./features/notifications/Notifications'))
const ProfileSettings = lazy(() => import('./features/profile/ProfileSettings'))

function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span className={compact ? 'flex items-center gap-2.5' : 'flex flex-col items-center gap-4'}>
      <span className="inline-flex size-11 items-center justify-center rounded-xl bg-navy text-lg font-black tracking-tight text-white shadow-card">
        L
      </span>
      {!compact && (
        <span className="text-center">
          <span className="block text-sm font-semibold tracking-tight text-ink">
            Likers <span className="text-brand-600">AMS</span>
          </span>
          <span className="mt-1 block text-[10px] font-medium uppercase tracking-[0.16em] text-slate-400">
            Attendance management suite
          </span>
        </span>
      )}
    </span>
  )
}

function SessionSplash({ message = 'Checking your session…' }: { message?: string }) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-5 bg-background px-6">
      <BrandMark />
      <div className="flex items-center gap-2 rounded-full border border-slate-200 bg-white px-3.5 py-1.5 text-xs font-medium text-slate-500 shadow-card">
        <span aria-hidden="true" className="size-1.5 animate-pulse rounded-full bg-brand-500" />
        <span role="status">{message}</span>
      </div>
    </div>
  )
}

function App() {
  const [user, setUser] = useState<AuthenticatedUser | null>(null)
  const [checkingSession, setCheckingSession] = useState(true)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [signingOut, setSigningOut] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    getCsrfToken()
      .then(() => currentUser())
      .then((authenticatedUser) => {
        if (active) setUser(authenticatedUser)
      })
      .catch((error: unknown) => {
        if (isUnauthorized(error)) clearWorkReportDrafts()
        if (active && !isUnauthorized(error)) {
          setErrorMessage('Unable to verify your session. Check your connection and try again.')
        }
      })
      .finally(() => {
        if (active) setCheckingSession(false)
      })

    return () => {
      active = false
    }
  }, [])

  async function submitLogin(values: LoginValues) {
    setIsSubmitting(true)
    setErrorMessage(null)
    setNotice(null)
    try {
      setUser(await login(values))
    } catch (error) {
      setErrorMessage(responseMessage(error, 'Sign-in failed. Check your details and try again.'))
    } finally {
      setIsSubmitting(false)
    }
  }

  async function submitPasswordChange(values: PasswordChangeValues) {
    setIsSubmitting(true)
    setErrorMessage(null)
    try {
      await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      })
      setUser(null)
      setNotice('Password changed. Sign in with your new password.')
    } catch (error) {
      if (isSessionExpired(error)) {
        clearWorkReportDrafts()
        setUser(null)
        setNotice('Your session expired. Sign in again.')
      } else {
        setErrorMessage(responseMessage(error, 'Password could not be changed. Try again.'))
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  async function signOut() {
    clearWorkReportDrafts()
    setSigningOut(true)
    setErrorMessage(null)
    try {
      await logout()
      setUser(null)
      setNotice('You have signed out.')
    } catch (error) {
      if (isSessionExpired(error)) {
        clearWorkReportDrafts()
        setUser(null)
        setNotice('Your session expired. Sign in again.')
      } else {
        setErrorMessage(responseMessage(error, 'Sign-out failed. Try again.'))
      }
    } finally {
      setSigningOut(false)
    }
  }

  let content

  if (checkingSession) {
    content = <SessionSplash />
  } else if (user?.mustChangePassword) {
    content = (
      <PasswordChangePage
        errorMessage={errorMessage}
        isSubmitting={isSubmitting}
        onSubmit={submitPasswordChange}
      />
    )
  } else if (user) {
    const isAdmin = user.role === 'ADMIN'
    const { role } = user

    content = (
      <Routes>
        <Route
          element={
            <ApplicationLayout
              onClearSignOutError={() => setErrorMessage(null)}
              onSignOut={() => void signOut()}
              signingOut={signingOut}
              signOutError={errorMessage}
              user={user}
            />
          }
        >
          <Route
            index
            element={
              <Suspense fallback={<PageLoading label="Loading dashboard…" />}>
                {isAdmin ? <AdminDashboard /> : <EmployeeDashboard />}
              </Suspense>
            }
          />
          <Route
            path="team"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading team attendance…" />}>
                  <TeamAttendance />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="attendance"
            element={
              isAdmin ? (
                <Navigate replace to="/" />
              ) : (
                <Suspense fallback={<PageLoading label="Loading your attendance…" />}>
                  <MyAttendance />
                </Suspense>
              )
            }
          />
          <Route
            path="hours"
            element={
              isAdmin ? (
                <Navigate replace to="/" />
              ) : (
                <Suspense fallback={<PageLoading label="Loading your hours…" />}>
                  <MyHours />
                </Suspense>
              )
            }
          />
          <Route
            path="tasks"
            element={
              isAdmin ? (
                <Navigate replace to="/" />
              ) : (
                <Suspense fallback={<PageLoading label="Loading your tasks…" />}>
                  <MyTasks />
                </Suspense>
              )
            }
          />
          <Route
            path="my-tasks/completed"
            element={
              isAdmin ? (
                <Navigate replace to="/" />
              ) : (
                <Suspense fallback={<PageLoading label="Loading completed tasks…" />}>
                  <EmployeeCompletedTasks />
                </Suspense>
              )
            }
          />
          <Route
            path="work-report"
            element={
              isAdmin ? (
                <Navigate replace to="/" />
              ) : (
                <Suspense fallback={<PageLoading label="Loading your work report…" />}>
                  <WorkReport loginId={user.loginId} />
                </Suspense>
              )
            }
          />
          <Route
            path="tasks/manage"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading task management…" />}>
                  <TaskManagement />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="tasks/completed"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading completed tasks…" />}>
                  <CompletedTasks />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="employees"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading employees…" />}>
                  <EmployeeManagement />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="schedules"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading schedules…" />}>
                  <ScheduleManagement />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="leave"
            element={
              <Suspense fallback={<PageLoading label="Loading leave…" />}>
                <LeaveManagement role={role} />
              </Suspense>
            }
          />
          <Route
            path="reports"
            element={
              <Suspense fallback={<PageLoading label="Loading reports…" />}>
                <AttendanceReports role={role} />
              </Suspense>
            }
          />
          <Route
            path="reports/payroll"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading payroll reports…" />}>
                  <PayrollReports />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="approvals"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading approvals…" />}>
                  <Approvals />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="work-report-inbox"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading work report inbox…" />}>
                  <AdminWorkReportInbox />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="settings"
            element={
              isAdmin ? (
                <Suspense fallback={<PageLoading label="Loading business settings…" />}>
                  <BusinessSettings />
                </Suspense>
              ) : (
                <Navigate replace to="/" />
              )
            }
          />
          <Route
            path="notifications"
            element={
              <Suspense fallback={<PageLoading label="Loading notifications…" />}>
                <Notifications />
              </Suspense>
            }
          />
          <Route
            path="profile"
            element={
              <Suspense fallback={<PageLoading label="Loading profile…" />}>
                <ProfileSettings />
              </Suspense>
            }
          />
          <Route path="*" element={<Navigate replace to="/" />} />
        </Route>
      </Routes>
    )
  } else {
    content = (
      <LoginPage
        errorMessage={errorMessage}
        isSubmitting={isSubmitting}
        notice={notice}
        onSubmit={submitLogin}
      />
    )
  }

  return <ToastProvider>{content}</ToastProvider>
}

export default App
