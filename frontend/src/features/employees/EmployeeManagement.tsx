import { zodResolver } from '@hookform/resolvers/zod'
import {
  Pencil,
  Plus,
  ShieldCheck,
  UserRound,
  UserRoundCheck,
  UserRoundX,
  Users,
} from 'lucide-react'
import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import {
  createEmployee,
  getWelcomeEmailStatus,
  listEmployees,
  setEmployeeActive,
  updateEmployee,
  type EmployeeCreateRequest,
  type EmployeePage,
  type EmployeeProfileRequest,
  type EmployeeRecord,
} from '../../api/employees'
import { ActionMenu } from '../../components/ui/ActionMenu'
import { AvatarWithName } from '../../components/ui/Avatar'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { ConfirmationDialog } from '../../components/ui/Modal'
import { Modal } from '../../components/ui/Modal'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { FilterDropdown } from '../../components/ui/FilterDropdown'
import {
  PasswordInput,
  TextInput,
} from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pagination } from '../../components/ui/Pagination'
import { SearchInput } from '../../components/ui/SearchInput'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { responseMessage } from '../../lib/errors'
import {
  fitsBcryptPasswordByteLimit,
  MIN_PASSWORD_LENGTH,
  PASSWORD_BCRYPT_BYTE_LIMIT_MESSAGE,
} from '../../utils/passwordPolicy'

const profileSchema = {
  loginId: z.string().trim().min(1, 'Enter a login ID.').max(100),
  employeeCode: z.string().trim().min(1, 'Enter an employee code.').max(50),
  email: z.string().trim().email('Enter a valid email address.').max(254),
  firstName: z.string().trim().min(1, 'Enter a first name.').max(80),
  lastName: z.string().trim().min(1, 'Enter a last name.').max(80),
  department: z.string().trim().max(100),
  designation: z.string().trim().max(100),
}

const createEmployeeSchema = z.object({
  ...profileSchema,
  initialPassword: z
    .string()
    .min(MIN_PASSWORD_LENGTH, `Use at least ${MIN_PASSWORD_LENGTH} characters.`),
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

export default function EmployeeManagement({ onBack }: { onBack?: () => void } = {}) {
  void onBack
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
    setLoading(true)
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
    setLoadError(null)
    setReloadCount((current) => current + 1)
  }, [])

  async function showWelcomeEmailFailureNotice(employeeId: number) {
    for (let attempt = 0; attempt < 8; attempt++) {
      try {
        const status = await getWelcomeEmailStatus(employeeId)
        if (status.message) {
          setNotice(status.message)
          return
        }
        if (status.status !== 'PENDING') return
      } catch {
        return
      }
      await new Promise((resolve) => window.setTimeout(resolve, 1000))
    }
  }

  async function saveEmployee(values: EmployeeFormValues) {
    setSaving(true)
    setActionError(null)
    setNotice(null)
    try {
      if (formMode === 'create') {
        const request: EmployeeCreateRequest = {
          ...profileRequest(values),
          initialPassword: values.initialPassword,
        }
        const created = await createEmployee(request)
        setNotice(
          'Employee created. The employee must change the temporary password at first sign-in.',
        )
        void showWelcomeEmailFailureNotice(created.id)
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
      setActionError(
        responseMessage(error, 'Employee could not be saved. Check the details and try again.'),
      )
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
    setNotice(null)
    try {
      await setEmployeeActive(employee.id, active)
      setNotice(active ? 'Employee activated.' : 'Employee deactivated.')
      setPendingStatusChange(null)
      refresh()
    } catch (error) {
      setActionError(
        responseMessage(error, 'Employee status could not be changed. Try again.'),
      )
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
    setLoadError(null)
    setPage(0)
    setFilters(nextFilters)
  }

  function changePage(nextPage: number) {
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

  const records = employees?.content ?? []
  const activeCount = records.filter((employee) => employee.active).length
  const inactiveCount = records.length - activeCount

  return (
    <div>
      <PageHeader
        actions={
          <Button
            disabled={formMode !== null || saving}
            icon={Plus}
            onClick={startCreate}
            variant="primary"
          >
            Add employee
          </Button>
        }
        description="Create and maintain employee accounts. Account changes are recorded in the business audit history."
        eyebrow="People operations"
        meta={
          employees && (
            <>
              <StatusBadge
                label={`${employees.totalElements} ${employees.totalElements === 1 ? 'employee' : 'employees'}`}
                status="ACTIVE"
              />
              <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
                <ShieldCheck aria-hidden="true" className="size-3.5 text-slate-400" />
                Admin access only
              </span>
            </>
          )
        }
        title="Employee management"
      />

      {notice && (
        <p
          className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] font-medium leading-5 text-emerald-800"
          role="status"
        >
          <UserRoundCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {notice}
        </p>
      )}
      {actionError && (
        <p
          className="mb-4 flex items-start gap-2.5 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-[13px] font-medium leading-5 text-red-800"
          role="alert"
        >
          {actionError}
        </p>
      )}

      {employees && (
        <section aria-label="Employee summary" className="mb-5 grid gap-4 sm:grid-cols-3">
          <DashboardStatCard
            detail="Accounts in the directory"
            icon={Users}
            label="Total employees"
            tone="brand"
            value={employees.totalElements.toLocaleString()}
          />
          <DashboardStatCard
            detail="On this page"
            icon={UserRoundCheck}
            label="Active accounts"
            tone="success"
            value={String(activeCount)}
          />
          <DashboardStatCard
            detail="On this page"
            icon={UserRoundX}
            label="Inactive accounts"
            tone="neutral"
            value={String(inactiveCount)}
          />
        </section>
      )}

      <Card>
        <CardHeader
          description="Search across names, codes, emails and departments, then narrow by account status."
          icon={UserRound}
          title="Employee directory"
        />
        <CardBody className="space-y-4">
          <form
            className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_12rem_auto] sm:items-end"
            onSubmit={applyFilters}
          >
            <SearchInput
              id="employee-search"
              label="Search employees"
              onValueChange={setSearchDraft}
              placeholder="Name, login ID, code, email, department"
              value={searchDraft}
            />
            <FilterDropdown
              label="Status"
              onChange={setActiveDraft}
              options={[
                { label: 'All employees', value: '' },
                { label: 'Active', value: 'true' },
                { label: 'Inactive', value: 'false' },
              ]}
              value={activeDraft}
            />
            <Button className="sm:px-4" type="submit" variant="secondary">
              Search
            </Button>
          </form>

          {loading && !employees ? (
            <PageLoading label="Loading employees…" />
          ) : loadError && !employees ? (
            <ErrorState
              description={loadError}
              onRetry={refresh}
              retryLabel="Retry"
              title="Employee directory unavailable"
            />
          ) : employees ? (
            <DataTable
              caption="Employee accounts"
              columns={[
                {
                  id: 'employee',
                  header: 'Employee',
                  cell: (employee: EmployeeRecord) => (
                    <AvatarWithName
                      name={`${employee.firstName} ${employee.lastName}`}
                      secondary={`@${employee.loginId}`}
                    />
                  ),
                },
                {
                  id: 'code',
                  header: 'Code',
                  cell: (employee: EmployeeRecord) => (
                    <span className="rounded-md bg-slate-100 px-2 py-1 font-mono text-[11px] font-semibold text-slate-600">
                      {employee.employeeCode}
                    </span>
                  ),
                },
                {
                  id: 'department',
                  header: 'Department',
                  cell: (employee: EmployeeRecord) => (
                    <div>
                      <p className="text-[13px] font-medium text-slate-700">
                        {employee.department || '—'}
                      </p>
                      <p className="text-[11px] text-slate-400">
                        {employee.designation || 'No designation'}
                      </p>
                    </div>
                  ),
                },
                {
                  id: 'email',
                  header: 'Email',
                  cell: (employee: EmployeeRecord) => (
                    <span className="whitespace-nowrap text-[13px] text-slate-600">
                      {employee.email}
                    </span>
                  ),
                },
                {
                  id: 'status',
                  header: 'Status',
                  cell: (employee: EmployeeRecord) => (
                    <StatusBadge status={employee.active ? 'ACTIVE' : 'INACTIVE'} />
                  ),
                },
                {
                  id: 'actions',
                  header: <span className="sr-only">Actions</span>,
                  className: 'text-right',
                  headerClassName: 'text-right',
                  cell: (employee: EmployeeRecord) => (
                    <div className="flex justify-end">
                      <ActionMenu
                        items={[
                          {
                            label: 'Edit details',
                            icon: Pencil,
                            onSelect: () => startEdit(employee),
                          },
                          {
                            label: employee.active ? 'Deactivate' : 'Activate',
                            icon: employee.active ? UserRoundX : UserRoundCheck,
                            tone: employee.active ? 'danger' : 'default',
                            onSelect: () => setPendingStatusChange(employee),
                          },
                        ]}
                        label={`Actions for ${employee.employeeCode}`}
                      />
                    </div>
                  ),
                },
              ]}
              data={records}
              emptyAction={
                <Button icon={Plus} onClick={startCreate} size="sm" variant="primary">
                  Add employee
                </Button>
              }
              emptyDescription={
                employees.totalElements === 0 && !filters.search && filters.active === undefined
                  ? 'Create the first employee account to begin building the directory.'
                  : 'No employee matches the current search and status filters.'
              }
              emptyIcon={UserRound}
              emptyTitle={employees.totalElements === 0 ? 'No employees yet' : 'No matching employees'}
              footer={
                <div className="border-t border-slate-100 px-4 py-3">
                  <Pagination
                    onPageChange={changePage}
                    page={employees.page}
                    pageSize={employees.size}
                    totalElements={employees.totalElements}
                    totalPages={employees.totalPages}
                  />
                </div>
              }
              getRowKey={(employee) => employee.id}
              minWidthClassName="min-w-[900px]"
            />
          ) : (
            <EmptyState
              description="Try adjusting the filters or add a new employee account."
              icon={UserRound}
              title="No employees found"
            />
          )}

          {loadError && employees && (
            <p
              className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-[13px] text-red-800"
              role="alert"
            >
              {loadError}{' '}
              <button
                className="font-semibold underline underline-offset-2"
                onClick={refresh}
                type="button"
              >
                Retry
              </button>
            </p>
          )}

          <p className="text-xs leading-5 text-slate-500">
            Deactivating an account blocks future sign-ins but keeps attendance, leave and audit
            history intact. Temporary passwords must be changed at first sign-in.
          </p>
        </CardBody>
      </Card>

      <Modal
        description={
          formMode === 'create'
            ? 'Create the account and set a temporary password. The employee changes it at first sign-in.'
            : 'Profile edits do not change the account role or password.'
        }
        onClose={() => {
          setFormMode(null)
          setEditing(null)
          setActionError(null)
        }}
        open={formMode !== null}
        size="lg"
        title={formMode === 'create' ? 'Add employee' : 'Edit employee'}
      >
        {formMode && (
          <EmployeeForm
            employee={editing ?? undefined}
            key={`${formMode}-${editing?.id ?? 'new'}`}
            mode={formMode}
            onCancel={() => {
              setFormMode(null)
              setEditing(null)
            }}
            onSubmit={saveEmployee}
            saving={saving}
          />
        )}
      </Modal>

      <ConfirmationDialog
        cancelLabel="Keep current status"
        confirmLabel={pendingStatusChange?.active ? 'Deactivate employee' : 'Activate employee'}
        description={
          pendingStatusChange?.active
            ? 'The employee will no longer be able to sign in. Attendance, leave and audit history are retained.'
            : 'The employee will be able to sign in again with their existing password.'
        }
        isLoading={saving}
        onClose={() => setPendingStatusChange(null)}
        onConfirm={() => void confirmStatusChange()}
        open={pendingStatusChange !== null}
        title={
          pendingStatusChange
            ? `${pendingStatusChange.active ? 'Deactivate' : 'Activate'} ${pendingStatusChange.employeeCode}?`
            : 'Change employee status'
        }
        tone={pendingStatusChange?.active ? 'danger' : 'success'}
      >
        {pendingStatusChange && (
          <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3.5">
            <AvatarWithName
              name={`${pendingStatusChange.firstName} ${pendingStatusChange.lastName}`}
              secondary={`${pendingStatusChange.employeeCode} · ${pendingStatusChange.email}`}
            />
          </div>
        )}
      </ConfirmationDialog>
    </div>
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
    <form className="space-y-5" noValidate onSubmit={handleSubmit(onSubmit)}>
      <div className="grid gap-4 sm:grid-cols-2">
        <TextInput
          {...register('loginId')}
          autoComplete="username"
          containerClassName="sm:col-span-1"
          data-autofocus
          error={errors.loginId?.message}
          id="employee-login-id"
          label="Login ID"
          required
        />
        <TextInput
          {...register('employeeCode')}
          error={errors.employeeCode?.message}
          id="employee-code"
          label="Employee code"
          required
        />
        <TextInput
          {...register('email')}
          autoComplete="email"
          containerClassName="sm:col-span-2"
          error={errors.email?.message}
          id="employee-email"
          label="Email"
          required
          type="email"
        />
        <TextInput
          {...register('firstName')}
          autoComplete="given-name"
          error={errors.firstName?.message}
          id="employee-first-name"
          label="First name"
          required
        />
        <TextInput
          {...register('lastName')}
          autoComplete="family-name"
          error={errors.lastName?.message}
          id="employee-last-name"
          label="Last name"
          required
        />
        <TextInput
          {...register('department')}
          error={errors.department?.message}
          id="employee-department"
          label="Department"
        />
        <TextInput
          {...register('designation')}
          error={errors.designation?.message}
          id="employee-designation"
          label="Designation"
        />
        {mode === 'create' && (
          <PasswordInput
            {...register('initialPassword')}
            autoComplete="new-password"
            containerClassName="sm:col-span-2"
            error={errors.initialPassword?.message}
            hint={`At least ${MIN_PASSWORD_LENGTH} characters. The employee must change it at first sign-in.`}
            id="employee-initial-password"
            label="Initial temporary password"
            required
          />
        )}
      </div>

      <div className="flex flex-wrap justify-end gap-2 border-t border-slate-100 pt-5">
        <Button disabled={saving} onClick={onCancel} variant="secondary">
          Cancel
        </Button>
        <Button
          icon={mode === 'create' ? Plus : Pencil}
          isLoading={saving}
          type="submit"
          variant="primary"
        >
          {mode === 'create' ? 'Create employee' : 'Save changes'}
        </Button>
      </div>
    </form>
  )
}
