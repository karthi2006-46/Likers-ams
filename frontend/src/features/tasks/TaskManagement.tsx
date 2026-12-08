import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { listEmployees } from '../../api/employees'
import {
  archiveTask,
  assignTask,
  createTask,
  listTaskAssignments,
  listTasks,
  updateTask,
  type TaskDefinition,
  type TaskDefinitionRequest,
  type TaskPriority,
  type TaskRecurrence,
} from '../../api/tasks'

const fieldClass = 'mt-1.5 min-h-10 w-full rounded-lg border border-border bg-white px-3 text-sm text-slate-900 outline-none focus:border-primary focus:ring-2 focus:ring-indigo-100'
const priorities: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']
const recurrences: TaskRecurrence[] = ['NONE', 'DAILY', 'WEEKLY']

const emptyTask: TaskDefinitionRequest = {
  title: '',
  description: null,
  projectName: null,
  priority: 'MEDIUM',
  recurrence: 'NONE',
  startsOn: null,
  dueOn: null,
}

export default function TaskManagement() {
  const queryClient = useQueryClient()
  const [archived, setArchived] = useState(false)
  const [editingTask, setEditingTask] = useState<TaskDefinition | null>(null)
  const [taskForm, setTaskForm] = useState<TaskDefinitionRequest>(emptyTask)
  const [assignmentTaskId, setAssignmentTaskId] = useState<number | null>(null)
  const [employeeId, setEmployeeId] = useState('')
  const [scheduledFor, setScheduledFor] = useState('')
  const [error, setError] = useState<string | null>(null)

  const tasks = useQuery({
    queryKey: ['tasks', 'admin', archived],
    queryFn: () => listTasks(archived),
  })
  const employees = useQuery({
    queryKey: ['employees', 'active', 'task-assignment'],
    queryFn: () => listEmployees({ active: true, size: 100 }),
  })
  const assignments = useQuery({
    queryKey: ['tasks', assignmentTaskId, 'assignments'],
    queryFn: () => {
      if (assignmentTaskId === null) throw new Error('Select a task to view its assignments.')
      return listTaskAssignments(assignmentTaskId)
    },
    enabled: assignmentTaskId !== null,
  })
  const saveTask = useMutation({
    mutationFn: (request: TaskDefinitionRequest) => editingTask
      ? updateTask(editingTask.id, request)
      : createTask(request),
    onSuccess: async () => {
      setError(null)
      setEditingTask(null)
      setTaskForm(emptyTask)
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'admin'] })
    },
    onError: () => setError('Task could not be saved. Check the details and try again.'),
  })
  const archive = useMutation({
    mutationFn: archiveTask,
    onSuccess: async () => {
      setError(null)
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'admin'] })
    },
    onError: () => setError('Task could not be archived. Refresh and try again.'),
  })
  const assign = useMutation({
    mutationFn: () => {
      if (assignmentTaskId === null || !employeeId || !scheduledFor) {
        throw new Error('Choose an employee and scheduled date.')
      }
      return assignTask(assignmentTaskId, { employeeId: Number(employeeId), scheduledFor })
    },
    onSuccess: async () => {
      setError(null)
      setEmployeeId('')
      setScheduledFor('')
      await queryClient.invalidateQueries({ queryKey: ['tasks', assignmentTaskId, 'assignments'] })
    },
    onError: () => setError('Assignment could not be scheduled. Refresh and try again.'),
  })

  function submitTask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    saveTask.mutate({
      ...taskForm,
      title: taskForm.title.trim(),
      description: taskForm.description?.trim() || null,
      projectName: taskForm.projectName?.trim() || null,
    })
  }

  function startEditing(task: TaskDefinition) {
    setEditingTask(task)
    setTaskForm({
      title: task.title,
      description: task.description,
      projectName: task.projectName,
      priority: task.priority,
      recurrence: task.recurrence,
      startsOn: task.startsOn,
      dueOn: task.dueOn,
    })
  }

  return (
    <div>
      <header className="mb-6">
        <p className="text-xs font-semibold uppercase tracking-[0.16em] text-primary">Administration</p>
        <h1 className="mt-1 text-2xl font-bold tracking-tight text-slate-950">Task management</h1>
        <p className="mt-2 text-sm text-muted">Create reusable task definitions and schedule employee assignments.</p>
      </header>

      {error && <p className="mb-5 rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800" role="alert">{error}</p>}

      <form className="mb-7 rounded-xl border border-border p-4 sm:p-5" onSubmit={submitTask}>
        <h2 className="mb-4 text-lg font-bold text-slate-950">{editingTask ? 'Edit task' : 'Create task'}</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <label className="block text-sm font-medium sm:col-span-2">
            Title
            <input className={fieldClass} maxLength={240} onChange={(event) => setTaskForm({ ...taskForm, title: event.target.value })} required value={taskForm.title} />
          </label>
          <label className="block text-sm font-medium sm:col-span-2">
            Description
            <textarea className={`${fieldClass} min-h-24 py-2`} maxLength={65000} onChange={(event) => setTaskForm({ ...taskForm, description: event.target.value })} value={taskForm.description ?? ''} />
          </label>
          <label className="block text-sm font-medium">
            Project
            <input className={fieldClass} maxLength={160} onChange={(event) => setTaskForm({ ...taskForm, projectName: event.target.value })} value={taskForm.projectName ?? ''} />
          </label>
          <label className="block text-sm font-medium">
            Priority
            <select className={fieldClass} onChange={(event) => setTaskForm({ ...taskForm, priority: event.target.value as TaskPriority })} value={taskForm.priority}>
              {priorities.map((priority) => <option key={priority} value={priority}>{priority}</option>)}
            </select>
          </label>
          <label className="block text-sm font-medium">
            Recurrence metadata
            <select className={fieldClass} onChange={(event) => setTaskForm({ ...taskForm, recurrence: event.target.value as TaskRecurrence })} value={taskForm.recurrence}>
              {recurrences.map((recurrence) => <option key={recurrence} value={recurrence}>{recurrence}</option>)}
            </select>
            <span className="mt-1 block text-xs text-muted">Recurrence is descriptive metadata; assignments are created explicitly.</span>
          </label>
          <label className="block text-sm font-medium">
            Starts on
            <input className={fieldClass} onChange={(event) => setTaskForm({ ...taskForm, startsOn: event.target.value || null })} type="date" value={taskForm.startsOn ?? ''} />
          </label>
          <label className="block text-sm font-medium">
            Due on
            <input className={fieldClass} onChange={(event) => setTaskForm({ ...taskForm, dueOn: event.target.value || null })} type="date" value={taskForm.dueOn ?? ''} />
          </label>
        </div>
        <div className="mt-4 flex flex-wrap gap-3">
          <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white disabled:opacity-50" disabled={saveTask.isPending} type="submit">
            {saveTask.isPending ? 'Saving…' : editingTask ? 'Update task' : 'Create task'}
          </button>
          {editingTask && <button className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold" onClick={() => { setEditingTask(null); setTaskForm(emptyTask) }} type="button">Cancel edit</button>}
        </div>
      </form>

      <section aria-labelledby="task-list-heading">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
          <h2 className="text-lg font-bold text-slate-950" id="task-list-heading">Task definitions</h2>
          <label className="inline-flex items-center gap-2 text-sm">
            <input checked={archived} onChange={(event) => setArchived(event.target.checked)} type="checkbox" />
            Show archived
          </label>
        </div>
        {tasks.isPending ? (
          <p className="py-8 text-center text-sm text-muted" role="status">Loading tasks…</p>
        ) : tasks.isError ? (
          <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800" role="alert">
            <p>Tasks could not be loaded.</p>
            <button className="mt-3 min-h-9 rounded-lg border border-rose-300 px-3 font-semibold" onClick={() => void tasks.refetch()} type="button">Retry</button>
          </div>
        ) : tasks.data.content.length === 0 ? (
          <p className="rounded-xl border border-border px-4 py-8 text-center text-sm text-muted">No task definitions found.</p>
        ) : (
          <div className="space-y-3">
            {tasks.data.content.map((task) => (
              <article className="rounded-xl border border-border p-4" key={task.id}>
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <h3 className="font-semibold text-slate-950">{task.title}</h3>
                    <p className="mt-1 text-sm text-muted">{task.projectName ?? 'No project'} · {task.priority} · {task.recurrence}</p>
                    {task.description && <p className="mt-2 whitespace-pre-wrap text-sm text-slate-700">{task.description}</p>}
                    {task.archived && <p className="mt-2 text-xs font-semibold text-muted">Archived</p>}
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {!task.archived && (
                      <>
                        <button className="min-h-9 rounded-lg border border-border px-3 text-sm font-semibold" onClick={() => startEditing(task)} type="button">Edit</button>
                        <button className="min-h-9 rounded-lg border border-border px-3 text-sm font-semibold" onClick={() => { setAssignmentTaskId(task.id); setError(null) }} type="button">Assign to employee</button>
                        <button className="min-h-9 rounded-lg border border-rose-200 px-3 text-sm font-semibold text-rose-700" disabled={archive.isPending} onClick={() => archive.mutate(task.id)} type="button">Archive</button>
                      </>
                    )}
                  </div>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>

      {assignmentTaskId !== null && (
        <section className="mt-7 rounded-xl border border-indigo-100 bg-indigo-50/50 p-4 sm:p-5">
          <div className="mb-4 flex items-center justify-between gap-3">
            <h2 className="text-lg font-bold text-slate-950">Schedule assignment</h2>
            <button className="min-h-9 rounded-lg border border-border bg-white px-3 text-sm font-semibold" onClick={() => setAssignmentTaskId(null)} type="button">Close</button>
          </div>
          {employees.isPending ? (
            <p className="text-sm text-muted" role="status">Loading active employees…</p>
          ) : employees.isError ? (
            <p className="text-sm text-rose-800" role="alert">Active employees could not be loaded. Refresh and try again.</p>
          ) : (
            <form className="grid gap-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end" onSubmit={(event) => { event.preventDefault(); assign.mutate() }}>
              <label className="block text-sm font-medium">
                Employee
                <select className={fieldClass} onChange={(event) => setEmployeeId(event.target.value)} required value={employeeId}>
                  <option value="">Select an employee</option>
                  {employees.data.content.map((employee) => (
                    <option key={employee.id} value={employee.id}>{employee.firstName} {employee.lastName} ({employee.employeeCode})</option>
                  ))}
                </select>
              </label>
              <label className="block text-sm font-medium">
                Scheduled for
                <input className={fieldClass} onChange={(event) => setScheduledFor(event.target.value)} required type="date" value={scheduledFor} />
              </label>
              <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white disabled:opacity-50" disabled={assign.isPending || employees.data.content.length === 0} type="submit">
                {assign.isPending ? 'Scheduling…' : 'Schedule assignment'}
              </button>
              {employees.data.content.length === 0 && <p className="text-sm text-muted sm:col-span-3">No active employees are available for assignment.</p>}
            </form>
          )}
          {assignments.isError && <p className="mt-4 text-sm text-muted">Existing assignments could not be loaded.</p>}
          {assignments.data && (
            <div className="mt-5 border-t border-indigo-100 pt-4">
              <h3 className="font-semibold text-slate-900">Existing assignments</h3>
              {assignments.data.content.length === 0
                ? <p className="mt-2 text-sm text-muted">No assignments have been scheduled.</p>
                : <ul className="mt-2 space-y-2 text-sm">
                    {assignments.data.content.map((assignment) => (
                      <li className="flex flex-wrap justify-between gap-2" key={assignment.id}>
                        <span>{assignment.employeeName} · {assignment.scheduledFor}</span>
                        <span className="text-muted">{assignment.status.replaceAll('_', ' ')}</span>
                      </li>
                    ))}
                  </ul>}
            </div>
          )}
        </section>
      )}
    </div>
  )
}
