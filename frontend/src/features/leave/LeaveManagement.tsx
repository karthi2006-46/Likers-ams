import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useId, useState, type FormEvent } from 'react'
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

type Role = AuthenticatedUser['role']

const fieldClass = 'min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm outline-none focus:border-primary focus:ring-4 focus:ring-indigo-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-indigo-700 focus-visible:outline-primary disabled:cursor-not-allowed disabled:opacity-60'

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

  const refresh = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['leave'] }),
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
    ])
  }
  const saveLeave = useMutation({
    mutationFn: () => editing
      ? updateScheduledLeave(editing.id, { leaveTypeId: Number(leaveTypeId), startsOn, endsOn, reason })
      : scheduleLeave({
        employeeId: Number(employeeId),
        leaveTypeId: Number(leaveTypeId),
        startsOn,
        endsOn,
        reason,
      }),
    onSuccess: async () => {
      resetLeaveForm()
      setError(null)
      await refresh()
    },
    onError: () => setError('Leave could not be saved. Check the dates and existing scheduled leave.'),
  })
  const saveType = useMutation({
    mutationFn: () => editingTypeId
      ? updateLeaveType(editingTypeId, { name: typeName, payTreatment })
      : createLeaveType({ name: typeName, payTreatment }),
    onSuccess: async () => {
      setTypeName('')
      setEditingTypeId(null)
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['leave', 'types'] })
    },
    onError: () => setError('Leave type could not be saved. The name may already be in use.'),
  })
  const toggleType = useMutation({
    mutationFn: ({ id, active }: { id: number; active: boolean }) => setLeaveTypeActive(id, active),
    onSuccess: async () => {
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
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }

  function submitLeave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    saveLeave.mutate()
  }

  function submitType(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    saveType.mutate()
  }

  if (leave.isPending || (isAdmin && (types.isPending || employees.isPending))) {
    return <p className="py-12 text-center text-sm text-muted" role="status">Loading leave information…</p>
  }
  if (leave.isError || !leave.data || (isAdmin && (types.isError || employees.isError))) {
    return (
      <section>
        <PageHeading isAdmin={isAdmin} />
        <div className="mt-6 rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800" role="alert">
          Leave information could not be loaded.
          <button className="ml-3 font-semibold underline" onClick={() => { void leave.refetch(); void types.refetch(); void employees.refetch() }} type="button">
            Retry
          </button>
        </div>
      </section>
    )
  }

  const activeTypes = types.data?.filter((type) => type.active) ?? []
  return (
    <section>
      <PageHeading isAdmin={isAdmin} />
      {error && <p className="mt-5 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2.5 text-sm text-rose-800" role="alert">{error}</p>}

      {isAdmin && (
        <div className="mt-6 grid gap-5 xl:grid-cols-[minmax(0,1.3fr)_minmax(18rem,0.7fr)]">
          <form className="space-y-4 rounded-xl border border-border p-5" onSubmit={submitLeave}>
            <h2 className="font-semibold">{editing ? 'Edit scheduled leave' : 'Schedule leave'}</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="block text-sm font-medium">
                Employee
                <select
                  className={`${fieldClass} mt-1.5`}
                  disabled={Boolean(editing)}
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
                </select>
              </label>
              <label className="block text-sm font-medium">
                Leave type
                <select className={`${fieldClass} mt-1.5`} onChange={(event) => setLeaveTypeId(event.target.value)} required value={leaveTypeId}>
                  <option value="">Select a type</option>
                  {types.data?.filter((type) => type.active || type.id === editing?.leaveTypeId).map((type) => (
                    <option key={type.id} value={type.id}>{type.name}{type.active ? '' : ' (inactive)'}</option>
                  ))}
                </select>
              </label>
              <label className="block text-sm font-medium">
                Start date
                <input className={`${fieldClass} mt-1.5`} onChange={(event) => setStartsOn(event.target.value)} required type="date" value={startsOn} />
              </label>
              <label className="block text-sm font-medium">
                End date
                <input className={`${fieldClass} mt-1.5`} min={startsOn || undefined} onChange={(event) => setEndsOn(event.target.value)} required type="date" value={endsOn} />
              </label>
            </div>
            <label className="block text-sm font-medium">
              Admin note
              <textarea className={`${fieldClass} mt-1.5 min-h-20 py-2`} maxLength={1000} onChange={(event) => setReason(event.target.value)} required value={reason} />
            </label>
            <div className="flex flex-wrap gap-3">
              <button className={buttonClass} disabled={saveLeave.isPending || activeTypes.length === 0 || !employees.data?.content.length} type="submit">
                {saveLeave.isPending ? 'Saving…' : editing ? 'Save changes' : 'Schedule leave'}
              </button>
              {editing && <button className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold" onClick={resetLeaveForm} type="button">Cancel edit</button>}
              {activeTypes.length === 0 && <span className="self-center text-sm text-muted">Create an active leave type first.</span>}
            </div>
          </form>

          <form className="space-y-4 rounded-xl border border-border p-5" onSubmit={submitType}>
            <h2 className="font-semibold">{editingTypeId ? 'Edit leave type' : 'Leave types'}</h2>
            <label className="block text-sm font-medium">
              Type name
              <input className={`${fieldClass} mt-1.5`} maxLength={100} onChange={(event) => setTypeName(event.target.value)} required value={typeName} />
            </label>
            <label className="block text-sm font-medium">
              Pay treatment
              <select className={`${fieldClass} mt-1.5`} onChange={(event) => setPayTreatment(event.target.value as LeavePayTreatment)} value={payTreatment}>
                <option value="PAID">Paid</option>
                <option value="UNPAID">Unpaid</option>
              </select>
            </label>
            <div className="flex gap-2">
              <button className={buttonClass} disabled={saveType.isPending} type="submit">
                {saveType.isPending ? 'Saving…' : editingTypeId ? 'Save type' : 'Add leave type'}
              </button>
              {editingTypeId && <button className="min-h-10 rounded-lg border border-border px-3 text-sm" onClick={() => { setEditingTypeId(null); setTypeName('') }} type="button">Cancel</button>}
            </div>
            <ul className="divide-y divide-border">
              {types.data?.map((type) => (
                <li className="flex items-center justify-between gap-3 py-2 text-sm" key={type.id}>
                  <span>{type.name} <span className="text-muted">({type.payTreatment.toLowerCase()}){!type.active && ' · inactive'}</span></span>
                  <span className="flex shrink-0 gap-2">
                    <button className="font-semibold text-primary" onClick={() => { setEditingTypeId(type.id); setTypeName(type.name); setPayTreatment(type.payTreatment) }} type="button">Edit</button>
                    <button className="font-semibold text-primary" disabled={toggleType.isPending} onClick={() => toggleType.mutate({ id: type.id, active: !type.active })} type="button">
                      {type.active ? 'Deactivate' : 'Activate'}
                    </button>
                  </span>
                </li>
              ))}
            </ul>
          </form>
        </div>
      )}

      <div className="mt-7 overflow-x-auto rounded-xl border border-border">
        <table className="w-full min-w-[720px] text-left text-sm">
          <thead className="bg-slate-50 text-xs uppercase tracking-wide text-muted">
            <tr>
              {isAdmin && <th className="px-4 py-3 font-semibold">Employee</th>}
              <th className="px-4 py-3 font-semibold">Leave type</th>
              <th className="px-4 py-3 font-semibold">Dates</th>
              <th className="px-4 py-3 font-semibold">Note</th>
              <th className="px-4 py-3 font-semibold">Status</th>
              {isAdmin && <th className="px-4 py-3 font-semibold">Actions</th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-border">
            {leave.data.content.map((item) => (
              <tr key={item.id}>
                {isAdmin && <td className="px-4 py-3">{item.employeeName}</td>}
                <td className="px-4 py-3">{item.leaveTypeName} <span className="text-xs text-muted">· {item.payTreatment.toLowerCase()}</span></td>
                <td className="px-4 py-3 whitespace-nowrap">{item.startsOn} – {item.endsOn}</td>
                <td className="max-w-56 px-4 py-3">{item.status === 'CANCELLED' ? item.cancellationReason : item.reason}</td>
                <td className="px-4 py-3">
                  <span className={`rounded-full px-2.5 py-1 text-xs font-semibold ${item.status === 'SCHEDULED' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
                    {item.status === 'SCHEDULED' ? 'Scheduled' : 'Cancelled'}
                  </span>
                </td>
                {isAdmin && (
                  <td className="px-4 py-3">
                    {item.status === 'SCHEDULED' ? (
                      <div className="flex gap-3">
                        <button className="font-semibold text-primary" onClick={() => beginEdit(item)} type="button">Edit</button>
                        <CancelLeaveButton
                          disabled={saveLeave.isPending}
                          onCancel={async (cancelReason) => {
                            try {
                              await cancelScheduledLeave(item.id, cancelReason)
                              setError(null)
                              await refresh()
                            } catch {
                              setError('Leave could not be cancelled.')
                            }
                          }}
                        />
                      </div>
                    ) : <span className="text-muted">—</span>}
                  </td>
                )}
              </tr>
            ))}
            {leave.data.content.length === 0 && (
              <tr><td className="px-4 py-10 text-center text-muted" colSpan={isAdmin ? 6 : 4}>No leave records to show.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}

function CancelLeaveButton({ disabled, onCancel }: { disabled: boolean; onCancel: (reason: string) => Promise<void> }) {
  const inputId = useId()
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  if (!open) {
    return <button className="font-semibold text-rose-700" disabled={disabled} onClick={() => setOpen(true)} type="button">Cancel</button>
  }
  return (
    <form className="flex min-w-64 items-center gap-2" onSubmit={(event) => {
      event.preventDefault()
      void onCancel(reason).then(() => { setOpen(false); setReason('') })
    }}>
      <label className="sr-only" htmlFor={inputId}>Cancellation reason</label>
      <input className="min-h-9 w-36 rounded border border-border px-2 text-xs" id={inputId} maxLength={1000} onChange={(event) => setReason(event.target.value)} placeholder="Cancellation reason" required value={reason} />
      <button className="font-semibold text-rose-700" disabled={disabled} type="submit">Confirm</button>
      <button className="text-muted" onClick={() => setOpen(false)} type="button">Close</button>
    </form>
  )
}

function PageHeading({ isAdmin }: { isAdmin: boolean }) {
  return (
    <header>
      <p className="text-xs font-semibold uppercase tracking-wide text-primary">{isAdmin ? 'Team calendar' : 'Read-only'}</p>
      <h1 className="mt-1 text-2xl font-semibold">{isAdmin ? 'Leave management' : 'My leave'}</h1>
      <p className="mt-2 text-sm text-muted">
        {isAdmin ? 'Schedule, update, and cancel employee leave. Overlapping scheduled dates are prevented.' : 'View leave scheduled by an administrator.'}
      </p>
    </header>
  )
}
