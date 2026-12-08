import { zodResolver } from '@hookform/resolvers/zod'
import { ArrowLeft, ChevronLeft, ChevronRight, Pencil, Plus, Search, UserRound } from 'lucide-react'
import { useCallback, useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import {
  createEmployee,
  listEmployees,
  setEmployeeActive,
  updateEmployee,
  type EmployeeCreateRequest,
  type EmployeePage,
  type EmployeeProfileRequest,
  type EmployeeRecord,
} from '../../api/employees'
import {
  fitsBcryptPasswordByteLimit,
  MIN_PASSWORD_LENGTH,
  PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
} from '../../utils/passwordPolicy'

const profileSchema = {
  loginId: z.string().trim().min(1, 'Enter a login ID.').max(100),
  employeeCode: z.string().trim().min(1, 'Enter an employee code.').max(50),
  email: z.string().trim().email('Enter a valid email address.').max(254),
  firstName: z.string().trim().min(1, 'Enter a first name.').max(100),
  lastName: z.string().trim().min(1, 'Enter a last name.').max(100),
  department: z.string().max(100),
  designation: z.string().max(100),
}

const createEmployeeSchema = z.object({
  ...profileSchema,
  initialPassword: z.string().min(
    MIN_PASSWORD_LENGTH,
    `Use at least ${MIN_PASSWORD_LENGTH} characters.`,
  ),
}).refine((value) => fitsBcryptPasswordByteLimit(value.initialPassword), {
  path: ['initialPassword'],
  message: PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
})

const updateEmployeeSchema = z.object({
  ...profileSchema,
  initialPassword: z.string(),
})

type EmployeeFormValues = z.infer<typeof createEmployeeSchema>
type EmployeeFormMode = 'create' | 'update'
type EmployeeFilters = { search: string; active?: boolean }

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

function profileRequest(values: EmployeeFormValues): EmployeeProfileRequest {
  return {
    loginId: values.loginId,
    employeeCode: values.employeeCode,
    email: values.email,
    firstName: values.firstName,
    lastName: values.lastName,
    department: values.department.trim() || null,
    designation: values.designation.trim() || null,
  }
}

export default function EmployeeManagement({ onBack }: { onBack: () => void }) {
  const [employees, setEmployees] = useState<EmployeePage | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [formMode, setFormMode] = useState<EmployeeFormMode | null>(null)
  const [editing, setEditing] = useState<EmployeeRecord | null>(null)
  const [pendingStatusChange, setPendingStatusChange] = useState<EmployeeRecord | null>(null)
  const [searchDraft, setSearchDraft] = useState('')
  const [activeDraft, setActiveDraft] = useState('')
  const [filters, setFilters] = useState<EmployeeFilters>({ search: '' })
  const [page, setPage] = useState(0)
  const [reloadCount, setReloadCount] = useState(0)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let active = true
    listEmployees({
      page,
      size: 20,
      search: filters.search,
      active: filters.active,
    })
      .then((result) => {
        if (active) setEmployees(result)
      })
      .catch(() => {
        if (active) setLoadError('Employees could not be loaded.')
      })
      .finally(() => {
        if (active) setLoading(false)
      })

    return () => {
      active = false
    }
  }, [filters, page, reloadCount])

  const refresh = useCallback(() => {
    setLoading(true)
    setLoadError(null)
    setReloadCount((current) => current + 1)
  }, [])

  async function saveEmployee(values: EmployeeFormValues) {
    setSaving(true)
    setActionError(null)
    try {
      if (formMode === 'create') {
        const request: EmployeeCreateRequest = {
          ...profileRequest(values),
          initialPassword: values.initialPassword,
        }
        await createEmployee(request)
        setNotice('Employee created. The employee must change the temporary password at first sign-in.')
      } else if (editing) {
        await updateEmployee(editing.id, profileRequest(values))
        setNotice('Employee details updated.')
      } else {
        return
      }
      setFormMode(null)
      setEditing(null)
      refresh()
    } catch (error) {
      setActionError(responseMessage(error, 'Employee could not be saved. Check the details and try again.'))
    } finally {
      setSaving(false)
    }
  }

  async function confirmStatusChange() {
    if (!pendingStatusChange) return
    const employee = pendingStatusChange
    const active = !employee.active
    setSaving(true)
    setActionError(null)
    try {
      await setEmployeeActive(employee.id, active)
      setNotice(active ? 'Employee activated.' : 'Employee deactivated.')
      setPendingStatusChange(null)
      refresh()
    } catch (error) {
      setActionError(responseMessage(error, 'Employee status could not be changed. Try again.'))
    } finally {
      setSaving(false)
    }
  }

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const nextFilters = {
      search: searchDraft.trim(),
      active: activeDraft === '' ? undefined : activeDraft === 'true',
    }
    setLoading(true)
    setLoadError(null)
    if (page === 0 && filters.search === nextFilters.search && filters.active === nextFilters.active) {
      refresh()
    } else {
      setPage(0)
      setFilters(nextFilters)
    }
  }

  function changePage(nextPage: number) {
    setLoading(true)
    setLoadError(null)
    setPage(nextPage)
  }

  function startCreate() {
    setNotice(null)
    setActionError(null)
    setEditing(null)
    setFormMode('create')
  }

  function startEdit(employee: EmployeeRecord) {
    setNotice(null)
    setActionError(null)
    setEditing(employee)
    setFormMode('update')
  }

  const totalPages = Math.max(employees?.totalPages ?? 0, 1)

  return (
    <section aria-labelledby="employee-management-heading" className="w-full">
      <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
        <div>
          <button
            className="mb-4 inline-flex min-h-9 items-center gap-2 rounded-lg px-2 text-sm font-medium text-muted hover:bg-slate-100 hover:text-ink focus-visible:outline-primary"
            onClick={onBack}
            type="button"
          >
            <ArrowLeft aria-hidden="true" size={16} />
            Back to workspace
          </button>
          <p className="text-xs font-semibold uppercase tracking-[0.14em] text-primary">Admin workspace</p>
          <h1 id="employee-management-heading" className="mt-1 text-3xl font-semibold tracking-tight">
            Employee management
          </h1>
          <p className="mt-2 text-sm text-muted">
            Create and maintain employee accounts. Account changes are recorded in the audit history.
          </p>
        </div>
        <button
          className="inline-flex min-h-11 items-center gap-2 rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-60"
          disabled={formMode === 'create' || saving}
          onClick={startCreate}
          type="button"
        >
          <Plus aria-hidden="true" size={17} />
          Add employee
        </button>
      </div>

      {notice && (
        <p className="mb-4 rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800" role="status">
          {notice}
        </p>
      )}
      {actionError && (
        <p className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800" role="alert">
          {actionError}
        </p>
      )}

      {formMode && (
        <EmployeeForm
          employee={editing ?? undefined}
          mode={formMode}
          onCancel={() => {
            setFormMode(null)
            setEditing(null)
          }}
          onSubmit={saveEmployee}
          saving={saving}
        />
      )}

      {pendingStatusChange && (
        <section
          aria-labelledby="status-confirmation-heading"
          className="mb-5 rounded-xl border border-amber-200 bg-amber-50 p-5"
          role="group"
        >
          <h2 id="status-confirmation-heading" className="font-semibold text-ink">
            {pendingStatusChange.active ? 'Deactivate' : 'Activate'} {pendingStatusChange.employeeCode}?
          </h2>
          <p className="mt-2 text-sm text-muted">
            {pendingStatusChange.active
              ? 'The employee will no longer be able to sign in. Attendance history is retained.'
              : 'The employee will be able to sign in again.'}
          </p>
          <div className="mt-4 flex flex-wrap gap-3">
            <button
              className="min-h-10 rounded-lg border border-border bg-white px-4 text-sm font-medium hover:bg-slate-50"
              disabled={saving}
              onClick={() => setPendingStatusChange(null)}
              type="button"
            >
              Cancel
            </button>
            <button
              className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
              disabled={saving}
              onClick={confirmStatusChange}
              type="button"
            >
              {saving ? 'Saving…' : 'Confirm status change'}
            </button>
          </div>
        </section>
      )}

      <form
        className="mb-5 flex flex-col gap-3 rounded-xl border border-border bg-white p-4 sm:flex-row sm:items-end"
        onSubmit={applyFilters}
      >
        <div className="min-w-0 flex-1">
          <label className="mb-1.5 block text-sm font-medium" htmlFor="employee-search">Search employees</label>
          <div className="relative">
            <Search aria-hidden="true" className="absolute left-3 top-1/2 -translate-y-1/2 text-muted" size={17} />
            <input
              className="min-h-11 w-full rounded-lg border border-border bg-white pl-10 pr-3 text-sm outline-none focus:border-primary focus:ring-4 focus:ring-indigo-100"
              id="employee-search"
              onChange={(event) => setSearchDraft(event.target.value)}
              placeholder="Name, login ID, code, email, department"
              value={searchDraft}
            />
          </div>
        </div>
        <div className="sm:w-44">
          <label className="mb-1.5 block text-sm font-medium" htmlFor="employee-status">Status</label>
          <select
            className="min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none focus:border-primary focus:ring-4 focus:ring-indigo-100"
            id="employee-status"
            onChange={(event) => setActiveDraft(event.target.value)}
            value={activeDraft}
          >
            <option value="">All employees</option>
            <option value="true">Active</option>
            <option value="false">Inactive</option>
          </select>
        </div>
        <button
          className="min-h-11 rounded-lg border border-border bg-white px-4 text-sm font-semibold hover:bg-slate-50 focus-visible:outline-primary"
          type="submit"
        >
          Search
        </button>
      </form>

      <div className="overflow-hidden rounded-xl border border-border bg-white shadow-card">
        {loading ? (
          <p className="p-8 text-center text-sm text-muted" role="status">Loading employees…</p>
        ) : loadError ? (
          <div className="p-8 text-center">
            <p className="text-sm text-rose-700" role="alert">{loadError}</p>
            <button
              className="mt-3 min-h-10 rounded-lg border border-border px-4 text-sm font-semibold hover:bg-slate-50"
              onClick={refresh}
              type="button"
            >
              Retry
            </button>
          </div>
        ) : employees?.content.length ? (
          <>
            <div className="overflow-x-auto">
              <table className="w-full min-w-[760px] text-left text-sm">
                <thead className="bg-slate-50 text-xs uppercase tracking-wide text-muted">
                  <tr>
                    <th className="px-5 py-3 font-semibold" scope="col">Employee</th>
                    <th className="px-5 py-3 font-semibold" scope="col">Code</th>
                    <th className="px-5 py-3 font-semibold" scope="col">Department</th>
                    <th className="px-5 py-3 font-semibold" scope="col">Email</th>
                    <th className="px-5 py-3 font-semibold" scope="col">Status</th>
                    <th className="px-5 py-3 font-semibold" scope="col"><span className="sr-only">Actions</span></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {employees.content.map((employee) => (
                    <tr key={employee.id} className="align-middle">
                      <td className="px-5 py-4">
                        <div className="font-medium text-ink">{employee.firstName} {employee.lastName}</div>
                        <div className="mt-1 text-xs text-muted">{employee.loginId}</div>
                      </td>
                      <td className="px-5 py-4 font-medium">{employee.employeeCode}</td>
                      <td className="px-5 py-4 text-muted">{employee.department || '—'}</td>
                      <td className="px-5 py-4 text-muted">{employee.email}</td>
                      <td className="px-5 py-4">
                        <span className={employee.active
                          ? 'inline-flex rounded-full bg-emerald-50 px-2.5 py-1 text-xs font-semibold text-emerald-700'
                          : 'inline-flex rounded-full bg-slate-100 px-2.5 py-1 text-xs font-semibold text-slate-600'}>
                          {employee.active ? 'Active' : 'Inactive'}
                        </span>
                      </td>
                      <td className="px-5 py-4">
                        <div className="flex items-center justify-end gap-2">
                          <button
                            aria-label={`Edit ${employee.employeeCode}`}
                            className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50 focus-visible:outline-primary"
                            disabled={saving}
                            onClick={() => startEdit(employee)}
                            type="button"
                          >
                            <Pencil aria-hidden="true" size={14} />
                            Edit
                          </button>
                          <button
                            className="min-h-9 rounded-lg border border-border px-3 text-xs font-semibold hover:bg-slate-50 focus-visible:outline-primary"
                            disabled={saving}
                            onClick={() => setPendingStatusChange(employee)}
                            type="button"
                          >
                            {employee.active ? 'Deactivate' : 'Activate'}
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-3 border-t border-border px-5 py-3 text-sm text-muted">
              <p>{employees.totalElements} employee{employees.totalElements === 1 ? '' : 's'}</p>
              <div className="flex items-center gap-3">
                <span>Page {page + 1} of {totalPages}</span>
                <button
                  aria-label="Previous page"
                  className="inline-flex size-9 items-center justify-center rounded-lg border border-border hover:bg-slate-50 disabled:opacity-40"
                  disabled={page === 0 || loading}
                  onClick={() => changePage(page - 1)}
                  type="button"
                >
                  <ChevronLeft aria-hidden="true" size={17} />
                </button>
                <button
                  aria-label="Next page"
                  className="inline-flex size-9 items-center justify-center rounded-lg border border-border hover:bg-slate-50 disabled:opacity-40"
                  disabled={page + 1 >= totalPages || loading}
                  onClick={() => changePage(page + 1)}
                  type="button"
                >
                  <ChevronRight aria-hidden="true" size={17} />
                </button>
              </div>
            </div>
          </>
        ) : (
          <div className="px-6 py-14 text-center">
            <div className="mx-auto flex size-12 items-center justify-center rounded-xl bg-indigo-50 text-primary">
              <UserRound aria-hidden="true" size={22} />
            </div>
            <h2 className="mt-4 font-semibold text-ink">No employees found</h2>
            <p className="mt-1 text-sm text-muted">Try another search or add an employee account.</p>
          </div>
        )}
      </div>
    </section>
  )
}

function EmployeeForm({
  employee,
  mode,
  onCancel,
  onSubmit,
  saving,
}: {
  employee?: EmployeeRecord
  mode: EmployeeFormMode
  onCancel: () => void
  onSubmit: (values: EmployeeFormValues) => Promise<void>
  saving: boolean
}) {
  const schema = mode === 'create' ? createEmployeeSchema : updateEmployeeSchema
  const {
    formState: { errors },
    handleSubmit,
    register,
  } = useForm<EmployeeFormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      loginId: employee?.loginId ?? '',
      employeeCode: employee?.employeeCode ?? '',
      email: employee?.email ?? '',
      firstName: employee?.firstName ?? '',
      lastName: employee?.lastName ?? '',
      department: employee?.department ?? '',
      designation: employee?.designation ?? '',
      initialPassword: '',
    },
  })

  return (
    <section aria-labelledby="employee-form-heading" className="mb-5 rounded-xl border border-border bg-white p-5 shadow-card">
      <h2 id="employee-form-heading" className="text-lg font-semibold">
        {mode === 'create' ? 'Add employee' : `Edit ${employee?.employeeCode}`}
      </h2>
      <p className="mt-1 text-sm text-muted">
        {mode === 'create'
          ? 'The employee must change this temporary password at first sign-in.'
          : 'Role and account password are not changed by profile edits.'}
      </p>
      <form className="mt-5 grid gap-4 sm:grid-cols-2" onSubmit={handleSubmit(onSubmit)} noValidate>
        <FormField error={errors.loginId?.message} id="employee-login-id" label="Login ID">
          <input
            {...register('loginId')}
            aria-describedby={errors.loginId ? 'employee-login-id-error' : undefined}
            aria-invalid={Boolean(errors.loginId)}
            autoComplete="username"
            id="employee-login-id"
          />
        </FormField>
        <FormField error={errors.employeeCode?.message} id="employee-code" label="Employee code">
          <input
            {...register('employeeCode')}
            aria-describedby={errors.employeeCode ? 'employee-code-error' : undefined}
            aria-invalid={Boolean(errors.employeeCode)}
            id="employee-code"
          />
        </FormField>
        <FormField error={errors.email?.message} id="employee-email" label="Email">
          <input
            {...register('email')}
            aria-describedby={errors.email ? 'employee-email-error' : undefined}
            aria-invalid={Boolean(errors.email)}
            autoComplete="email"
            id="employee-email"
            type="email"
          />
        </FormField>
        <FormField error={errors.firstName?.message} id="employee-first-name" label="First name">
          <input
            {...register('firstName')}
            aria-describedby={errors.firstName ? 'employee-first-name-error' : undefined}
            aria-invalid={Boolean(errors.firstName)}
            autoComplete="given-name"
            id="employee-first-name"
          />
        </FormField>
        <FormField error={errors.lastName?.message} id="employee-last-name" label="Last name">
          <input
            {...register('lastName')}
            aria-describedby={errors.lastName ? 'employee-last-name-error' : undefined}
            aria-invalid={Boolean(errors.lastName)}
            autoComplete="family-name"
            id="employee-last-name"
          />
        </FormField>
        <FormField error={errors.department?.message} id="employee-department" label="Department">
          <input
            {...register('department')}
            aria-describedby={errors.department ? 'employee-department-error' : undefined}
            aria-invalid={Boolean(errors.department)}
            id="employee-department"
          />
        </FormField>
        <FormField error={errors.designation?.message} id="employee-designation" label="Designation">
          <input
            {...register('designation')}
            aria-describedby={errors.designation ? 'employee-designation-error' : undefined}
            aria-invalid={Boolean(errors.designation)}
            id="employee-designation"
          />
        </FormField>
        {mode === 'create' && (
          <FormField error={errors.initialPassword?.message} id="employee-initial-password" label="Initial temporary password">
            <input
              {...register('initialPassword')}
              aria-describedby={errors.initialPassword ? 'employee-initial-password-error' : undefined}
              aria-invalid={Boolean(errors.initialPassword)}
              autoComplete="new-password"
              id="employee-initial-password"
              type="password"
            />
          </FormField>
        )}
        <div className="flex flex-wrap gap-3 sm:col-span-2">
          <button
            className="min-h-11 rounded-lg bg-primary px-4 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60"
            disabled={saving}
            type="submit"
          >
            {saving ? 'Saving…' : mode === 'create' ? 'Create employee' : 'Save changes'}
          </button>
          <button
            className="min-h-11 rounded-lg border border-border bg-white px-4 text-sm font-semibold hover:bg-slate-50 disabled:opacity-60"
            disabled={saving}
            onClick={onCancel}
            type="button"
          >
            Cancel
          </button>
        </div>
      </form>
    </section>
  )
}

function FormField({
  children,
  error,
  id,
  label,
}: {
  children: ReactNode
  error?: string
  id: string
  label: string
}) {
  return (
    <div>
      <label className="mb-1.5 block text-sm font-medium" htmlFor={id}>{label}</label>
      <div className="[&_input]:min-h-11 [&_input]:w-full [&_input]:rounded-lg [&_input]:border [&_input]:border-border [&_input]:bg-white [&_input]:px-3 [&_input]:text-sm [&_input]:outline-none [&_input]:focus:border-primary [&_input]:focus:ring-4 [&_input]:focus:ring-indigo-100">
        {children}
      </div>
      {error && <p className="mt-1 text-xs text-rose-700" id={`${id}-error`}>{error}</p>}
    </div>
  )
}
