import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CalendarDays,
  CalendarRange,
  CheckCircle2,
  Pencil,
  Plus,
} from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { listEmployees } from '../../api/employees'
import {
  cancelScheduledLeave,
  createLeaveType,
  listMyLeave,
  listTeamLeave,
  listLeaveTypes,
  scheduleLeave,
  setLeaveTypeActive,
  updateLeaveType,
  updateScheduledLeave,
  type LeavePayTreatment,
  type ScheduledLeave,
} from '../../api/leave'
import type { AuthenticatedUser } from '../../api/auth'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DataTable } from '../../components/ui/DataTable'
import {
  DateField,
  SelectField,
  TextInput,
  TextareaField,
} from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateRange } from '../../lib/format'

type Role = AuthenticatedUser['role']

export default function LeaveManagement({ role }: { role: Role }) {
  const isAdmin = role === 'ADMIN'
  const queryClient = useQueryClient()
  const leave = useQuery({
    queryKey: ['leave', isAdmin ? 'team' : 'mine'],
    queryFn: isAdmin ? listTeamLeave : listMyLeave,
  })
  const types = useQuery({
    queryKey: ['leave', 'types'],
    queryFn: listLeaveTypes,
    enabled: isAdmin,
  })
  const employees = useQuery({
    queryKey: ['employees', 'active', 0, 100],
    queryFn: () => listEmployees({ page: 0, size: 100, active: true }),
    enabled: isAdmin,
  })
  const [employeeId, setEmployeeId] = useState('')
  const [leaveTypeId, setLeaveTypeId] = useState('')
  const [startsOn, setStartsOn] = useState('')
  const [endsOn, setEndsOn] = useState('')
  const [reason, setReason] = useState('')
  const [editing, setEditing] = useState<ScheduledLeave | null>(null)
  const [typeName, setTypeName] = useState('')
  const [payTreatment, setPayTreatment] = useState<LeavePayTreatment>('PAID')
  const [editingTypeId, setEditingTypeId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [cancelTarget, setCancelTarget] = useState<ScheduledLeave | null>(null)
  const [cancelReason, setCancelReason] = useState('')
  const [cancelError, setCancelError] = useState<string | null>(null)
  const [cancelling, setCancelling] = useState(false)

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['leave'] }),
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
    ])
  }
  const saveLeave = useMutation({
    mutationFn: () =>
      editing
        ? updateScheduledLeave(editing.id, {
            leaveTypeId: Number(leaveTypeId),
            startsOn,
            endsOn,
            reason,
          })
        : scheduleLeave({
            employeeId: Number(employeeId),
            leaveTypeId: Number(leaveTypeId),
            startsOn,
            endsOn,
            reason,
          }),
    onSuccess: async () => {
      const wasEditing = editing !== null
      resetLeaveForm()
      setError(null)
      setNotice(wasEditing ? 'Scheduled leave updated.' : 'Leave scheduled for the employee.')
      await refresh()
    },
    onError: () =>
      setError('Leave could not be saved. Check the dates and any existing scheduled leave.'),
  })
  const saveType = useMutation({
    mutationFn: () =>
      editingTypeId
        ? updateLeaveType(editingTypeId, { name: typeName, payTreatment })
        : createLeaveType({ name: typeName, payTreatment }),
    onSuccess: async () => {
      setTypeName('')
      setEditingTypeId(null)
      setError(null)
      setNotice('Leave type saved.')
      await queryClient.invalidateQueries({ queryKey: ['leave', 'types'] })
    },
    onError: () => setError('Leave type could not be saved. The name may already be in use.'),
  })
  const toggleType = useMutation({
    mutationFn: ({ id, active }: { id: number; active: boolean }) => setLeaveTypeActive(id, active),
    onSuccess: async () => {
      setNotice('Leave type status updated.')
      await queryClient.invalidateQueries({ queryKey: ['leave', 'types'] })
    },
    onError: () => setError('Leave type status could not be updated.'),
  })

  function resetLeaveForm() {
    setEmployeeId('')
    setLeaveTypeId('')
    setStartsOn('')
    setEndsOn('')
    setReason('')
    setEditing(null)
  }

  function beginEdit(item: ScheduledLeave) {
    setEditing(item)
    setEmployeeId(String(item.employeeId))
    setLeaveTypeId(String(item.leaveTypeId))
    setStartsOn(item.startsOn)
    setEndsOn(item.endsOn)
    setReason(item.reason)
    setError(null)
    setNotice(null)
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  function submitLeave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setNotice(null)
    saveLeave.mutate()
  }

  function submitType(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    setNotice(null)
    saveType.mutate()
  }

  async function confirmCancel() {
    if (!cancelTarget) return
    setCancelling(true)
    setCancelError(null)
    try {
      await cancelScheduledLeave(cancelTarget.id, cancelReason)
      setError(null)
      setNotice('Scheduled leave cancelled.')
      setCancelTarget(null)
      setCancelReason('')
      await refresh()
    } catch {
      setCancelError('Leave could not be cancelled. Try again.')
    } finally {
      setCancelling(false)
    }
  }

  if (leave.isPending || (isAdmin && (types.isPending || employees.isPending))) {
    return <PageLoading label="Loading leave information…" />
  }
  if (leave.isError || !leave.data || (isAdmin && (types.isError || employees.isError))) {
    return (
      <div>
        <PageHeader
          description={
            isAdmin
              ? 'Schedule, update and cancel employee leave.'
              : 'View leave scheduled by an administrator.'
          }
          eyebrow={isAdmin ? 'Team calendar' : 'My time'}
          title={isAdmin ? 'Leave management' : 'My leave'}
        />
        <ErrorState
          description="Leave information could not be loaded. Check your connection and try again."
          onRetry={() => {
            void leave.refetch()
            if (isAdmin) {
              void types.refetch()
              void employees.refetch()
            }
          }}
          title="Leave information unavailable"
        />
      </div>
    )
  }

  const activeTypes = types.data?.filter((type) => type.active) ?? []
  const records = leave.data.content
  const scheduledCount = records.filter((item) => item.status === 'SCHEDULED').length
  const cancelledCount = records.length - scheduledCount

  return (
    <div>
      <PageHeader
        description={
          isAdmin
            ? 'Schedule, update and cancel employee leave. Overlapping scheduled dates are prevented by the server.'
            : 'View leave scheduled by an administrator. Leave is read-only for employees.'
        }
        eyebrow={isAdmin ? 'Team calendar' : 'My time'}
        meta={
          <>
            <StatusBadge status="SCHEDULED" label={`${scheduledCount} scheduled`} />
            {isAdmin && cancelledCount > 0 && (
              <StatusBadge status="CANCELLED" label={`${cancelledCount} cancelled`} />
            )}
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarRange aria-hidden="true" className="size-3.5 text-slate-400" />
              {isAdmin ? 'Team records' : 'Read-only view'}
            </span>
          </>
        }
        title={isAdmin ? 'Leave management' : 'My leave'}
      />

      {notice && (
        <p
          className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] font-medium leading-5 text-emerald-800"
          role="status"
        >
          <CheckCircle2 aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {notice}
        </p>
      )}
      {error && (
        <p
          className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-[13px] font-medium leading-5 text-red-800"
          role="alert"
        >
          {error}
        </p>
      )}

      {isAdmin && (
        <div className="mb-5 grid gap-5 xl:grid-cols-[minmax(0,1.25fr)_minmax(0,0.75fr)]">
          <Card>
            <CardHeader
              description={
                editing
                  ? 'Update the scheduled dates, type or admin note.'
                  : 'Create a leave record for one employee. Overlaps are rejected.'
              }
              icon={CalendarDays}
              title={editing ? 'Edit scheduled leave' : 'Schedule leave'}
            />
            <CardBody>
              <form className="space-y-4" onSubmit={submitLeave}>
                <div className="grid gap-4 sm:grid-cols-2">
                  <SelectField
                    disabled={Boolean(editing)}
                    id="leave-employee"
                    label="Employee"
                    onChange={(event) => setEmployeeId(event.target.value)}
                    required
                    value={employeeId}
                  >
                    <option value="">Select an employee</option>
                    {employees.data?.content.map((employee) => (
                      <option key={employee.id} value={employee.id}>
                        {employee.employeeCode} — {employee.firstName} {employee.lastName}
                      </option>
                    ))}
                  </SelectField>
                  <SelectField
                    id="leave-type"
                    label="Leave type"
                    onChange={(event) => setLeaveTypeId(event.target.value)}
                    required
                    value={leaveTypeId}
                  >
                    <option value="">Select a type</option>
                    {types.data
                      ?.filter((type) => type.active || type.id === editing?.leaveTypeId)
                      .map((type) => (
                        <option key={type.id} value={type.id}>
                          {type.name}
                          {type.active ? '' : ' (inactive)'}
                        </option>
                      ))}
                  </SelectField>
                  <DateField
                    id="leave-start"
                    label="Start date"
                    onChange={(event) => setStartsOn(event.target.value)}
                    required
                    value={startsOn}
                  />
                  <DateField
                    id="leave-end"
                    label="End date"
                    min={startsOn || undefined}
                    onChange={(event) => setEndsOn(event.target.value)}
                    required
                    value={endsOn}
                  />
                </div>
                <TextareaField
                  id="leave-reason"
                  label="Admin note"
                  maxLength={1000}
                  onChange={(event) => setReason(event.target.value)}
                  placeholder="Why is this leave being scheduled?"
                  required
                  value={reason}
                />
                <div className="flex flex-wrap items-center gap-3">
                  <Button
                    disabled={
                      saveLeave.isPending ||
                      activeTypes.length === 0 ||
                      !employees.data?.content.length
                    }
                    icon={editing ? Pencil : Plus}
                    isLoading={saveLeave.isPending}
                    type="submit"
                    variant="primary"
                  >
                    {editing ? 'Save changes' : 'Schedule leave'}
                  </Button>
                  {editing && (
                    <Button onClick={resetLeaveForm} variant="secondary">
                      Cancel edit
                    </Button>
                  )}
                  {activeTypes.length === 0 && (
                    <span className="text-[13px] text-slate-500">
                      Create an active leave type first.
                    </span>
                  )}
                </div>
              </form>
            </CardBody>
          </Card>

          <Card>
            <CardHeader
              description="Paid or unpaid classifications used when scheduling leave."
              icon={CalendarRange}
              title={editingTypeId ? 'Edit leave type' : 'Leave types'}
            />
            <CardBody className="space-y-4">
              <form className="space-y-3" onSubmit={submitType}>
                <TextInput
                  id="leave-type-name"
                  label="Type name"
                  maxLength={100}
                  onChange={(event) => setTypeName(event.target.value)}
                  required
                  value={typeName}
                />
                <SelectField
                  id="leave-type-treatment"
                  label="Pay treatment"
                  onChange={(event) => setPayTreatment(event.target.value as LeavePayTreatment)}
                  value={payTreatment}
                >
                  <option value="PAID">Paid</option>
                  <option value="UNPAID">Unpaid</option>
                </SelectField>
                <div className="flex flex-wrap gap-2">
                  <Button
                    isLoading={saveType.isPending}
                    size="sm"
                    type="submit"
                    variant="primary"
                  >
                    {editingTypeId ? 'Save type' : 'Add leave type'}
                  </Button>
                  {editingTypeId && (
                    <Button
                      onClick={() => {
                        setEditingTypeId(null)
                        setTypeName('')
                      }}
                      size="sm"
                      variant="secondary"
                    >
                      Cancel
                    </Button>
                  )}
                </div>
              </form>

              <ul className="divide-y divide-slate-100 border-t border-slate-100">
                {types.data?.map((type) => (
                  <li className="flex items-center justify-between gap-3 py-2.5" key={type.id}>
                    <div className="min-w-0">
                      <p className="truncate text-[13px] font-medium text-ink">{type.name}</p>
                      <p className="mt-0.5 text-[11px] text-slate-500">
                        {type.payTreatment === 'PAID' ? 'Paid' : 'Unpaid'}
                        {!type.active && ' · Inactive'}
                      </p>
                    </div>
                    <div className="flex shrink-0 gap-1">
                      <Button
                        onClick={() => {
                          setEditingTypeId(type.id)
                          setTypeName(type.name)
                          setPayTreatment(type.payTreatment)
                          setNotice(null)
                        }}
                        size="sm"
                        variant="ghost"
                      >
                        Edit
                      </Button>
                      <Button
                        disabled={toggleType.isPending}
                        onClick={() => toggleType.mutate({ id: type.id, active: !type.active })}
                        size="sm"
                        variant="ghost"
                      >
                        {type.active ? 'Deactivate' : 'Activate'}
                      </Button>
                    </div>
                  </li>
                ))}
                {types.data?.length === 0 && (
                  <li className="py-4 text-center text-[13px] text-slate-500">
                    No leave types configured.
                  </li>
                )}
              </ul>
            </CardBody>
          </Card>
        </div>
      )}

      <Card>
        <CardHeader
          description={
            isAdmin
              ? 'All scheduled leave for active employees, newest first.'
              : 'Leave scheduled for you by an administrator.'
          }
          icon={CalendarDays}
          title={isAdmin ? 'Team leave records' : 'My leave records'}
        />
        <CardBody>
          <DataTable
            caption={isAdmin ? 'Team leave records' : 'My leave records'}
            columns={[
              ...(isAdmin
                ? [
                    {
                      id: 'employee',
                      header: 'Employee',
                      cell: (item: ScheduledLeave) => (
                        <div>
                          <p className="text-[13px] font-semibold text-ink">{item.employeeName}</p>
                          <p className="text-[11px] text-slate-500">Leave #{item.id}</p>
                        </div>
                      ),
                    },
                  ]
                : []),
              {
                id: 'type',
                header: 'Leave type',
                cell: (item: ScheduledLeave) => (
                  <div>
                    <p className="text-[13px] font-medium text-slate-700">{item.leaveTypeName}</p>
                    <div className="mt-0.5">
                      <StatusBadge status={item.payTreatment} />
                    </div>
                  </div>
                ),
              },
              {
                id: 'dates',
                header: 'Dates',
                cell: (item: ScheduledLeave) => (
                  <span className="whitespace-nowrap text-[13px] text-slate-600">
                    {formatDateRange(item.startsOn, item.endsOn)}
                  </span>
                ),
              },
              {
                id: 'note',
                header: 'Note',
                cell: (item: ScheduledLeave) => (
                  <p className="max-w-64 text-[12px] leading-5 text-slate-600">
                    {item.status === 'CANCELLED' ? item.cancellationReason : item.reason}
                  </p>
                ),
              },
              {
                id: 'status',
                header: 'Status',
                cell: (item: ScheduledLeave) => <StatusBadge status={item.status} />,
              },
              ...(isAdmin
                ? [
                    {
                      id: 'actions',
                      header: <span className="sr-only">Actions</span>,
                      className: 'text-right',
                      headerClassName: 'text-right',
                      cell: (item: ScheduledLeave) =>
                        item.status === 'SCHEDULED' ? (
                          <div className="flex justify-end gap-1">
                            <Button
                              onClick={() => beginEdit(item)}
                              size="sm"
                              variant="ghost"
                            >
                              Edit
                            </Button>
                            <Button
                              disabled={saveLeave.isPending}
                              onClick={() => {
                                setCancelTarget(item)
                                setCancelReason('')
                                setCancelError(null)
                              }}
                              size="sm"
                              variant="ghost"
                            >
                              Cancel
                            </Button>
                          </div>
                        ) : (
                          <div className="flex justify-end">
                            <span className="px-2 text-xs text-slate-300">—</span>
                          </div>
                        ),
                    },
                  ]
                : []),
            ]}
            data={records}
            emptyDescription={
              isAdmin
                ? 'Schedule leave for an employee to create the first record.'
                : 'Leave scheduled by an administrator will appear here.'
            }
            emptyIcon={CalendarDays}
            emptyTitle={isAdmin ? 'No leave records yet' : 'No leave scheduled'}
            getRowKey={(item) => item.id}
            minWidthClassName={isAdmin ? 'min-w-[900px]' : 'min-w-[720px]'}
          />
        </CardBody>
      </Card>

      <Modal
        description={
          cancelTarget
            ? `${cancelTarget.employeeName} · ${formatDateRange(cancelTarget.startsOn, cancelTarget.endsOn)}`
            : undefined
        }
        footer={
          <>
            <Button disabled={cancelling} onClick={() => setCancelTarget(null)} variant="secondary">
              Keep leave
            </Button>
            <Button
              disabled={!cancelReason.trim()}
              isLoading={cancelling}
              onClick={() => void confirmCancel()}
              variant="danger"
            >
              Cancel scheduled leave
            </Button>
          </>
        }
        onClose={() => {
          setCancelTarget(null)
          setCancelReason('')
          setCancelError(null)
        }}
        open={cancelTarget !== null}
        size="sm"
        title="Cancel scheduled leave"
      >
        <div className="space-y-4">
          <p className="rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-[13px] leading-5 text-amber-800">
            The leave record is kept for audit purposes with a cancellation reason. The employee is
            notified.
          </p>
          <TextareaField
            data-autofocus
            error={cancelError ?? undefined}
            id="leave-cancellation-reason"
            label="Cancellation reason"
            maxLength={1000}
            onChange={(event) => setCancelReason(event.target.value)}
            placeholder="Explain why this leave is being cancelled"
            required
            value={cancelReason}
          />
        </div>
      </Modal>
    </div>
  )
}
