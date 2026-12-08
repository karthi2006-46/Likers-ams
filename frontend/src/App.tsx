import { zodResolver } from '@hookform/resolvers/zod'
import { BadgeCheck, Clock3, LockKeyhole, LogOut, ShieldCheck } from 'lucide-react'
import { lazy, Suspense, useEffect, useState } from 'react'
import { useForm, type UseFormRegisterReturn } from 'react-hook-form'
import { z } from 'zod'
import {
  changePassword,
  currentUser,
  getCsrfToken,
  login,
  logout,
  type AuthenticatedUser,
} from './api/auth'
import EmployeeManagement from './features/employees/EmployeeManagement'
import Workspace from './features/dashboard/Workspace'
import {
  fitsBcryptPasswordByteLimit,
  MIN_PASSWORD_LENGTH,
  PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
} from './utils/passwordPolicy'

const ScheduleManagement = lazy(() => import('./features/schedules/ScheduleManagement'))

const loginSchema = z.object({
  loginId: z.string().trim().min(1, 'Enter your login ID.'),
  password: z.string().min(1, 'Enter your password.'),
})

const passwordChangeSchema = z.object({
  currentPassword: z.string().min(1, 'Enter your current password.'),
  newPassword: z.string().min(MIN_PASSWORD_LENGTH, `Use at least ${MIN_PASSWORD_LENGTH} characters.`),
  confirmPassword: z.string().min(1, 'Confirm your new password.'),
}).refine((value) => fitsBcryptPasswordByteLimit(value.newPassword), {
  path: ['newPassword'],
  message: PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
}).refine((value) => value.newPassword === value.confirmPassword, {
  path: ['confirmPassword'],
  message: 'The passwords do not match.',
})

type LoginValues = z.infer<typeof loginSchema>
type PasswordChangeValues = z.infer<typeof passwordChangeSchema>

function responseMessage(error: unknown, fallback: string): string {
  if (
    typeof error === 'object'
    && error !== null
    && 'response' in error
    && typeof error.response === 'object'
    && error.response !== null
    && 'data' in error.response
    && typeof error.response.data === 'object'
    && error.response.data !== null
    && 'message' in error.response.data
    && typeof error.response.data.message === 'string'
  ) {
    return error.response.data.message
  }
  return fallback
}

function isUnauthorized(error: unknown): boolean {
  return typeof error === 'object'
    && error !== null
    && 'response' in error
    && typeof error.response === 'object'
    && error.response !== null
    && 'status' in error.response
    && error.response.status === 401
}

function isSessionExpired(error: unknown): boolean {
  if (!isUnauthorized(error)) return false
  return typeof error === 'object'
    && error !== null
    && 'response' in error
    && typeof error.response === 'object'
    && error.response !== null
    && 'data' in error.response
    && typeof error.response.data === 'object'
    && error.response.data !== null
    && 'code' in error.response.data
    && (error.response.data.code === 'UNAUTHENTICATED'
      || error.response.data.code === 'SESSION_EXPIRED')
}

function App() {
  const [user, setUser] = useState<AuthenticatedUser | null>(null)
  const [checkingSession, setCheckingSession] = useState(true)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [managingEmployees, setManagingEmployees] = useState(false)
  const [managingSchedules, setManagingSchedules] = useState(false)

  useEffect(() => {
    let active = true
    getCsrfToken()
      .then(() => currentUser())
      .then((authenticatedUser) => {
        if (active) setUser(authenticatedUser)
      })
      .catch((error: unknown) => {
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
      setManagingEmployees(false)
      setManagingSchedules(false)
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
      setManagingEmployees(false)
      setManagingSchedules(false)
      setNotice('Password changed. Sign in with your new password.')
    } catch (error) {
      if (isSessionExpired(error)) {
        setUser(null)
        setManagingEmployees(false)
        setManagingSchedules(false)
        setNotice('Your session expired. Sign in again.')
      } else {
        setErrorMessage(responseMessage(error, 'Password could not be changed. Try again.'))
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  async function signOut() {
    setIsSubmitting(true)
    setErrorMessage(null)
    try {
      await logout()
      setUser(null)
      setManagingEmployees(false)
      setManagingSchedules(false)
      setNotice('You have signed out.')
    } catch (error) {
      if (isSessionExpired(error)) {
        setUser(null)
        setManagingEmployees(false)
        setManagingSchedules(false)
        setNotice('Your session expired. Sign in again.')
      } else {
        setErrorMessage(responseMessage(error, 'Sign-out failed. Try again.'))
      }
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <main className="min-h-screen animate-fade-in bg-background px-5 py-8 text-ink transition-colors duration-500 sm:px-8 sm:py-10">
      <div className="mx-auto flex min-h-[calc(100vh-5rem)] max-w-6xl flex-col">
        <header className="flex items-center gap-3 transition-transform duration-300 ease-out hover:scale-[1.01]">
          <div
            aria-hidden="true"
            className="flex size-11 items-center justify-center rounded-xl bg-primary text-lg font-bold text-white shadow-card transition-all duration-300 hover:rotate-3 hover:scale-105"
          >
            L
          </div>
          <div>
            <p className="text-sm font-bold tracking-[0.12em]">LIKERS SOFTWARE SOLUTIONS</p>
            <p className="mt-0.5 text-xs text-muted">Attendance Management System</p>
          </div>
        </header>

        {user?.role === 'ADMIN' && managingEmployees ? (
          <section className="my-auto w-full py-10">
            <EmployeeManagement onBack={() => setManagingEmployees(false)} />
          </section>
        ) : user?.role === 'ADMIN' && managingSchedules ? (
          <section className="my-auto w-full py-10">
            <Suspense fallback={<p className="py-12 text-center text-sm text-muted" role="status">Loading schedule management…</p>}>
              <ScheduleManagement onBack={() => setManagingSchedules(false)} />
            </Suspense>
          </section>
        ) : user && !user.mustChangePassword ? (
          <section className="my-auto w-full py-8">
            <Workspace
              onOpenEmployees={() => { setManagingSchedules(false); setManagingEmployees(true) }}
              onOpenSchedules={() => { setManagingEmployees(false); setManagingSchedules(true) }}
              onSignOut={() => { void signOut() }}
              user={user}
            />
          </section>
        ) : (
          <section className="my-auto grid gap-10 py-12 md:grid-cols-[1fr_0.9fr] md:items-center md:gap-16 md:py-20">
          <div className="max-w-xl">
            <div className="mb-5 inline-flex items-center gap-2 rounded-full border border-indigo-100 bg-indigo-50 px-3 py-1.5 text-xs font-semibold text-primary">
              <ShieldCheck aria-hidden="true" size={15} />
              Secure employee workspace
            </div>
            <h1 className="animate-slide-up text-4xl font-semibold leading-tight tracking-tight sm:text-5xl">
              Focus on your work.
              <span className="mt-1 block text-primary">We’ll keep the day clear.</span>
            </h1>
            <p className="animate-slide-up mt-5 max-w-lg text-base leading-7 text-muted delay-75">
              Sign in to access your Likers attendance workspace. Your attendance starts only
              when you explicitly clock in.
            </p>
            <div className="animate-slide-up mt-8 flex items-center gap-3 text-sm text-muted delay-150">
              <span className="flex size-9 items-center justify-center rounded-lg border border-border bg-white text-primary transition-transform duration-300 hover:-rotate-12">
                <Clock3 aria-hidden="true" size={18} />
              </span>
              <span>Signing in does not start attendance.</span>
            </div>
          </div>

          <div className="w-full max-w-md animate-scale-in justify-self-center delay-100 md:justify-self-end">
            <div className="rounded-2xl border border-border bg-white p-6 shadow-card transition-all duration-300 hover:shadow-lg sm:p-8">
              {checkingSession ? (
                <div className="py-12 text-center text-sm text-muted" role="status">
                  Checking your session…
                </div>
              ) : user?.mustChangePassword ? (
                <PasswordChangeForm
                  errorMessage={errorMessage}
                  isSubmitting={isSubmitting}
                  onSubmit={submitPasswordChange}
                />
              ) : user ? (
                <section aria-labelledby="signed-in-heading">
                  <div className="mb-5 flex size-12 items-center justify-center rounded-xl bg-emerald-50 text-emerald-700">
                    <BadgeCheck aria-hidden="true" size={23} />
                  </div>
                  <p className="text-xs font-semibold uppercase tracking-[0.14em] text-muted">
                    {user.role} workspace
                  </p>
                  <h2 id="signed-in-heading" className="mt-2 text-2xl font-semibold">
                    You are signed in
                  </h2>
                  <p className="mt-2 text-sm text-muted">Welcome, {user.loginId}.</p>
                  <p className="mt-6 rounded-xl border border-border bg-slate-50 p-4 text-sm leading-6 text-muted">
                    Attendance has not started. Clock in separately from your attendance workspace.
                  </p>
                  {errorMessage && <ErrorBanner message={errorMessage} />}
                  {user.role === 'ADMIN' && (
                    <div className="mt-6 space-y-3">
                      <button
                        className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-primary"
                        onClick={() => { setManagingSchedules(false); setManagingEmployees(true) }}
                        type="button"
                      >
                        Manage employees
                      </button>
                      <button
                        className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border border-border px-4 text-sm font-semibold transition hover:bg-slate-50 focus-visible:outline-primary"
                        onClick={() => { setManagingEmployees(false); setManagingSchedules(true) }}
                        type="button"
                      >
                        Manage schedules and holidays
                      </button>
                    </div>
                  )}
                  <button
                    className="mt-3 inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border border-border px-4 text-sm font-semibold transition hover:bg-slate-50 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-60"
                    disabled={isSubmitting}
                    onClick={signOut}
                    type="button"
                  >
                    <LogOut aria-hidden="true" size={17} />
                    {isSubmitting ? 'Signing out…' : 'Sign out'}
                  </button>
                </section>
              ) : (
                <LoginForm
                  errorMessage={errorMessage}
                  isSubmitting={isSubmitting}
                  notice={notice}
                  onSubmit={submitLogin}
                />
              )}
            </div>
            <p className="mt-4 text-center text-xs text-muted">
              Protected access for authorized Likers team members
            </p>
          </div>
          </section>
        )}

        <footer className="border-t border-border py-5 text-xs text-muted">
          © Likers Software Solutions
        </footer>
      </div>
    </main>
  )
}

function LoginForm({
  errorMessage,
  isSubmitting,
  notice,
  onSubmit,
}: {
  errorMessage: string | null
  isSubmitting: boolean
  notice: string | null
  onSubmit: (values: LoginValues) => Promise<void>
}) {
  const {
    formState: { errors },
    handleSubmit,
    register,
  } = useForm<LoginValues>({ resolver: zodResolver(loginSchema) })

  return (
    <section aria-labelledby="login-heading">
      <div className="mb-5 flex size-12 items-center justify-center rounded-xl bg-indigo-50 text-primary">
        <LockKeyhole aria-hidden="true" size={22} />
      </div>
      <h2 id="login-heading" className="text-2xl font-semibold">
        Sign in to Likers AMS
      </h2>
      <p className="mt-2 text-sm leading-6 text-muted">
        Use your assigned login ID and password to continue.
      </p>
      {notice && (
        <p className="mt-5 rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2.5 text-sm text-emerald-800" role="status">
          {notice}
        </p>
      )}
      {errorMessage && <ErrorBanner message={errorMessage} />}
      <form className="mt-6 space-y-4" onSubmit={handleSubmit(onSubmit)} noValidate>
        <div>
          <label className="mb-1.5 block text-sm font-medium" htmlFor="login-id">
            Login ID
          </label>
          <input
            {...register('loginId')}
            autoComplete="username"
            className="min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none transition placeholder:text-slate-400 focus:border-primary focus:ring-4 focus:ring-indigo-100"
            id="login-id"
            placeholder="Enter your login ID"
            aria-invalid={Boolean(errors.loginId)}
          />
          {errors.loginId && <FieldError message={errors.loginId.message} />}
        </div>
        <div>
          <label className="mb-1.5 block text-sm font-medium" htmlFor="login-password">
            Password
          </label>
          <input
            {...register('password')}
            autoComplete="current-password"
            className="min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none transition placeholder:text-slate-400 focus:border-primary focus:ring-4 focus:ring-indigo-100"
            id="login-password"
            type="password"
            placeholder="Enter your password"
            aria-invalid={Boolean(errors.password)}
          />
          {errors.password && <FieldError message={errors.password.message} />}
        </div>
        <button
          className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-60"
          disabled={isSubmitting}
          type="submit"
        >
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
      <p className="mt-5 text-center text-xs text-muted">Signing in does not start attendance.</p>
    </section>
  )
}

function PasswordChangeForm({
  errorMessage,
  isSubmitting,
  onSubmit,
}: {
  errorMessage: string | null
  isSubmitting: boolean
  onSubmit: (values: PasswordChangeValues) => Promise<void>
}) {
  const {
    formState: { errors },
    handleSubmit,
    register,
  } = useForm<PasswordChangeValues>({ resolver: zodResolver(passwordChangeSchema) })

  return (
    <section aria-labelledby="password-change-heading">
      <div className="mb-5 flex size-12 items-center justify-center rounded-xl bg-indigo-50 text-primary">
        <LockKeyhole aria-hidden="true" size={22} />
      </div>
      <p className="text-xs font-semibold uppercase tracking-[0.14em] text-primary">
        First sign-in security
      </p>
      <h2 id="password-change-heading" className="mt-2 text-2xl font-semibold">
        Change your temporary password
      </h2>
      <p className="mt-2 text-sm leading-6 text-muted">
        Choose a new password with at least {MIN_PASSWORD_LENGTH} characters and no more than 72 UTF-8 bytes.
        You’ll sign in again after it changes.
      </p>
      {errorMessage && <ErrorBanner message={errorMessage} />}
      <form className="mt-6 space-y-4" onSubmit={handleSubmit(onSubmit)} noValidate>
        <PasswordField
          error={errors.currentPassword?.message}
          id="current-password"
          label="Current password"
          register={register('currentPassword')}
        />
        <PasswordField
          error={errors.newPassword?.message}
          id="new-password"
          label="New password"
          register={register('newPassword')}
        />
        <PasswordField
          error={errors.confirmPassword?.message}
          id="confirm-new-password"
          label="Confirm new password"
          register={register('confirmPassword')}
        />
        <button
          className="inline-flex min-h-11 w-full items-center justify-center rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-60"
          disabled={isSubmitting}
          type="submit"
        >
          {isSubmitting ? 'Updating password…' : 'Change password'}
        </button>
      </form>
    </section>
  )
}

function PasswordField({
  error,
  id,
  label,
  register,
}: {
  error?: string
  id: string
  label: string
  register: UseFormRegisterReturn
}) {
  return (
    <div>
      <label className="mb-1.5 block text-sm font-medium" htmlFor={id}>{label}</label>
      <input
        {...register}
        autoComplete={id === 'current-password' ? 'current-password' : 'new-password'}
        aria-invalid={Boolean(error)}
        className="min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none transition focus:border-primary focus:ring-4 focus:ring-indigo-100"
        id={id}
        type="password"
      />
      {error && <FieldError message={error} />}
    </div>
  )
}

function ErrorBanner({ message }: { message: string }) {
  return (
    <p className="mt-5 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2.5 text-sm text-rose-800" role="alert">
      {message}
    </p>
  )
}

function FieldError({ message }: { message?: string }) {
  return <p className="mt-1.5 text-xs text-rose-700">{message}</p>
}

export default App
