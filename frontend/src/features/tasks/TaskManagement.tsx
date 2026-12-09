import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Archive,
  CalendarCheck2,
  CheckSquare,
  ClipboardList,
  ListChecks,
  Pencil,
  Plus,
  UserRoundPlus,
} from 'lucide-react'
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
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { ConfirmationDialog, Modal } from '../../components/ui/Modal'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import {
  CheckboxField,
  DateField,
  SelectField,
  TextInput,
  TextareaField,
} from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatShortDate } from '../../lib/format'

const priorities: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT']
const recurrences: TaskRecurrence[] = ['NONE', 'DAILY', 'WEEKLY']

const priorityLabels: Record<TaskPriority, string> = {
  LOW: 'Low',
  MEDIUM: 'Medium',
  HIGH: 'High',
  URGENT: 'Urgent',
}

const recurrenceLabels: Record<TaskRecurrence, string> = {
  NONE: 'One-off',
  DAILY: 'Daily',
  WEEKLY: 'Weekly',
}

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
  const [formOpen, setFormOpen] = useState(false)
  const [assignmentTaskId, setAssignmentTaskId] = useState<number | null>(null)
  const [employeeId, setEmployeeId] = useState('')
  const [scheduledFor, setScheduledFor] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [archiveTarget, setArchiveTarget] = useState<TaskDefinition | null>(null)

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
    mutationFn: (request: TaskDefinitionRequest) =>
      editingTask ? updateTask(editingTask.id, request) : createTask(request),
    onSuccess: async () => {
      setError(null)
      setNotice(editingTask ? 'Task definition updated.' : 'Task definition created.')
      setEditingTask(null)
      setTaskForm(emptyTask)
      setFormOpen(false)
      await queryClient.invalidateQueries({ queryKey: ['tasks', 'admin'] })
    },
    onError: () => setError('Task could not be saved. Check the details and try again.'),
  })
  const archive = useMutation({
    mutationFn: archiveTask,
    onSuccess: async () => {
      setError(null)
      setNotice('Task archived. Existing assignments keep their history.')
      setArchiveTarget(null)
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
      setNotice('Task assignment scheduled.')
      setEmployeeId('')
      setScheduledFor('')
      await queryClient.invalidateQueries({ queryKey: ['tasks', assignmentTaskId, 'assignments'] })
    },
    onError: () => setError('Assignment could not be scheduled. Refresh and try again.'),
  })

  function startCreate() {
    setEditingTask(null)
    setTaskForm(emptyTask)
    setFormOpen(true)
    setError(null)
    setNotice(null)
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
    setFormOpen(true)
    setError(null)
    setNotice(null)
  }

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

  const records = tasks.data?.content ?? []
  const assignmentTask = records.find((task) => task.id === assignmentTaskId)

  if (tasks.isPending || employees.isPending) {
    return <PageLoading label="Loading task management…" />
  }

  return (
    <div>
      <PageHeader
        actions={
          <Button icon={Plus} onClick={startCreate} variant="primary">
            Create task
          </Button>
        }
        description="Create reusable task definitions and schedule explicit employee assignments."
        eyebrow="Work planning"
        meta={
          <>
            <StatusBadge
              status="ACTIVE"
              label={`${records.filter((task) => !task.archived).length} active ${records.filter((task) => !task.archived).length === 1 ? 'definition' : 'definitions'}`}
            />
            <StatusBadge status="PENDING" label={`${records.filter((task) => task.priority === 'URGENT').length} urgent`} />
          </>
        }
        title="Task management"
      />

      {notice && (
        <p
          className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-[13px] font-medium leading-5 text-emerald-800"
          role="status"
        >
          <CheckSquare aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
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

      <section aria-label="Task summary" className="mb-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail="Available to assign"
          icon={ListChecks}
          label="Task definitions"
          tone="brand"
          value={String(records.filter((task) => !task.archived).length)}
        />
        <DashboardStatCard
          detail="High and urgent priority"
          icon={ClipboardList}
          label="Needs attention"
          tone="warning"
          value={String(
            records.filter(
              (task) => !task.archived && (task.priority === 'HIGH' || task.priority === 'URGENT'),
            ).length,
          )}
        />
        <DashboardStatCard
          detail="Recurring definitions"
          icon={CalendarCheck2}
          label="Recurring"
          tone="info"
          value={String(records.filter((task) => task.recurrence !== 'NONE').length)}
        />
        <DashboardStatCard
          detail="Preserved for history"
          icon={Archive}
          label="Archived"
          tone="neutral"
          value={String(records.filter((task) => task.archived).length)}
        />
      </section>

      <Card>
        <CardHeader
          action={
            <label className="inline-flex cursor-pointer items-center gap-2 text-[13px] font-medium text-slate-600">
              <input
                checked={archived}
                className="size-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1"
                onChange={(event) => setArchived(event.target.checked)}
                type="checkbox"
              />
              Show archived
            </label>
          }
          description="Reusable definitions. Assignments are always created explicitly with a scheduled date."
          icon={ClipboardList}
          title="Task definitions"
        />
        <CardBody>
          {tasks.isPending ? (
            <PageLoading label="Loading tasks…" />
          ) : tasks.isError ? (
            <ErrorState
              description="Task definitions could not be loaded. Check your connection and try again."
              onRetry={() => void tasks.refetch()}
              retryLabel="Retry"
              title="Tasks unavailable"
            />
          ) : records.length === 0 ? (
            <EmptyState
              action={
                <Button icon={Plus} onClick={startCreate} size="sm" variant="primary">
                  Create task
                </Button>
              }
              description={
                archived
                  ? 'Archived tasks will appear here once definitions are archived.'
                  : 'Create the first reusable task definition to begin assigning work.'
              }
              icon={CheckSquare}
              title={archived ? 'No archived tasks' : 'No task definitions yet'}
            />
          ) : (
            <DataTable
              caption="Task definitions"
              columns={[
                {
                  id: 'task',
                  header: 'Task',
                  cell: (task: TaskDefinition) => (
                    <div className="min-w-0">
                      <p className="text-[13px] font-semibold text-ink">{task.title}</p>
                      <p className="mt-0.5 text-[11px] text-slate-500">
                        {task.projectName ?? 'No project'}
                      </p>
                      {task.description && (
                        <p className="mt-1 line-clamp-2 max-w-md text-[11px] leading-4 text-slate-500">
                          {task.description}
                        </p>
                      )}
                    </div>
                  ),
                },
                {
                  id: 'priority',
                  header: 'Priority',
                  cell: (task: TaskDefinition) => <StatusBadge status={task.priority} />,
                },
                {
                  id: 'recurrence',
                  header: 'Recurrence',
                  cell: (task: TaskDefinition) => (
                    <span className="text-[13px] text-slate-600">
                      {recurrenceLabels[task.recurrence]}
                    </span>
                  ),
                },
                {
                  id: 'window',
                  header: 'Schedule window',
                  cell: (task: TaskDefinition) => (
                    <div className="whitespace-nowrap text-[12px] leading-5 text-slate-600">
                      <p>{task.startsOn ? formatShortDate(task.startsOn) : 'No start date'}</p>
                      <p className="text-[11px] text-slate-400">
                        {task.dueOn ? `Due ${formatShortDate(task.dueOn)}` : 'No due date'}
                      </p>
                    </div>
                  ),
                },
                {
                  id: 'status',
                  header: 'Status',
                  cell: (task: TaskDefinition) => (
                    <StatusBadge status={task.archived ? 'CANCELLED' : 'ACTIVE'} label={task.archived ? 'Archived' : 'Active'} />
                  ),
                },
                {
                  id: 'actions',
                  header: <span className="sr-only">Actions</span>,
                  className: 'text-right',
                  headerClassName: 'text-right',
                  cell: (task: TaskDefinition) =>
                    task.archived ? (
                      <div className="flex justify-end">
                        <span className="px-2 text-xs text-slate-300">—</span>
                      </div>
                    ) : (
                      <div className="flex flex-wrap justify-end gap-1">
                        <Button icon={Pencil} onClick={() => startEditing(task)} size="sm" variant="ghost">
                          Edit
                        </Button>
                        <Button
                          icon={UserRoundPlus}
                          onClick={() => {
                            setAssignmentTaskId(task.id)
                            setError(null)
                            setNotice(null)
                          }}
                          size="sm"
                          variant="secondary"
                        >
                          Assign to employee
                        </Button>
                        <Button
                          icon={Archive}
                          onClick={() => setArchiveTarget(task)}
                          size="sm"
                          variant="ghost"
                        >
                          Archive
                        </Button>
                      </div>
                    ),
                },
              ]}
              data={records}
              emptyDescription="Archived tasks will appear here once definitions are archived."
              emptyTitle={archived ? 'No archived tasks' : 'No task definitions'}
              getRowKey={(task) => task.id}
              minWidthClassName="min-w-[980px]"
            />
          )}
        </CardBody>
      </Card>

      <Modal
        description="Definitions describe the reusable work. Assignments are scheduled separately."
        onClose={() => {
          setFormOpen(false)
          setEditingTask(null)
          setTaskForm(emptyTask)
        }}
        open={formOpen}
        size="lg"
        title={editingTask ? 'Edit task' : 'Create task'}
      >
        <form className="space-y-4" onSubmit={submitTask}>
          <TextInput
            data-autofocus
            id="task-title"
            label="Title"
            maxLength={240}
            onChange={(event) => setTaskForm({ ...taskForm, title: event.target.value })}
            required
            value={taskForm.title}
          />
          <TextareaField
            id="task-description"
            label="Description"
            maxLength={65000}
            onChange={(event) =>
              setTaskForm({ ...taskForm, description: event.target.value })
            }
            value={taskForm.description ?? ''}
          />
          <div className="grid gap-4 sm:grid-cols-2">
            <TextInput
              id="task-project"
              label="Project"
              maxLength={160}
              onChange={(event) =>
                setTaskForm({ ...taskForm, projectName: event.target.value })
              }
              value={taskForm.projectName ?? ''}
            />
            <SelectField
              id="task-priority"
              label="Priority"
              onChange={(event) =>
                setTaskForm({ ...taskForm, priority: event.target.value as TaskPriority })
              }
              value={taskForm.priority}
            >
              {priorities.map((priority) => (
                <option key={priority} value={priority}>
                  {priorityLabels[priority]}
                </option>
              ))}
            </SelectField>
            <SelectField
              hint="Recurrence is descriptive metadata. Assignments are created explicitly."
              id="task-recurrence"
              label="Recurrence metadata"
              onChange={(event) =>
                setTaskForm({ ...taskForm, recurrence: event.target.value as TaskRecurrence })
              }
              value={taskForm.recurrence}
            >
              {recurrences.map((recurrence) => (
                <option key={recurrence} value={recurrence}>
                  {recurrenceLabels[recurrence]}
                </option>
              ))}
            </SelectField>
            <DateField
              id="task-starts-on"
              label="Starts on"
              onChange={(event) =>
                setTaskForm({ ...taskForm, startsOn: event.target.value || null })
              }
              value={taskForm.startsOn ?? ''}
            />
            <DateField
              id="task-due-on"
              label="Due on"
              min={taskForm.startsOn ?? undefined}
              onChange={(event) =>
                setTaskForm({ ...taskForm, dueOn: event.target.value || null })
              }
              value={taskForm.dueOn ?? ''}
            />
          </div>
          <div className="flex flex-wrap justify-end gap-2 border-t border-slate-100 pt-5">
            <Button
              onClick={() => {
                setFormOpen(false)
                setEditingTask(null)
                setTaskForm(emptyTask)
              }}
              variant="secondary"
            >
              Cancel
            </Button>
            <Button
              icon={editingTask ? Pencil : Plus}
              isLoading={saveTask.isPending}
              type="submit"
              variant="primary"
            >
              {editingTask ? 'Update task' : 'Create task'}
            </Button>
          </div>
        </form>
      </Modal>

      <Modal
        description={
          assignmentTask
            ? `Schedule "${assignmentTask.title}" for one employee.`
            : 'Schedule an assignment.'
        }
        onClose={() => {
          setAssignmentTaskId(null)
          setEmployeeId('')
          setScheduledFor('')
        }}
        open={assignmentTaskId !== null}
        size="lg"
        title="Schedule assignment"
      >
        <div className="space-y-5">
          <form
            className="grid gap-4 sm:grid-cols-[minmax(0,1fr)_12rem_auto] sm:items-end"
            onSubmit={(event) => {
              event.preventDefault()
              assign.mutate()
            }}
          >
            {employees.isPending ? (
              <p className="text-[13px] text-slate-500 sm:col-span-3" role="status">
                Loading active employees…
              </p>
            ) : employees.isError ? (
              <p className="text-[13px] text-red-700 sm:col-span-3" role="alert">
                Active employees could not be loaded. Refresh and try again.
              </p>
            ) : (
              <>
                <SelectField
                  id="assignment-employee"
                  label="Employee"
                  onChange={(event) => setEmployeeId(event.target.value)}
                  required
                  value={employeeId}
                >
                  <option value="">Select an employee</option>
                  {employees.data?.content.map((employee) => (
                    <option key={employee.id} value={employee.id}>
                      {employee.firstName} {employee.lastName} ({employee.employeeCode})
                    </option>
                  ))}
                </SelectField>
                <DateField
                  id="assignment-scheduled-for"
                  label="Scheduled for"
                  onChange={(event) => setScheduledFor(event.target.value)}
                  required
                  value={scheduledFor}
                />
                <Button
                  disabled={
                    assign.isPending ||
                    !employeeId ||
                    !scheduledFor ||
                    (employees.data?.content.length ?? 0) === 0
                  }
                  icon={CalendarCheck2}
                  isLoading={assign.isPending}
                  type="submit"
                  variant="primary"
                >
                  Schedule assignment
                </Button>
              </>
            )}
          </form>

          {assignments.data && (
            <section aria-label="Existing assignments" className="border-t border-slate-100 pt-4">
              <h3 className="text-[13px] font-semibold text-ink">Existing assignments</h3>
              {assignments.data.content.length === 0 ? (
                <p className="mt-2 rounded-xl border border-dashed border-slate-200 px-4 py-6 text-center text-[13px] text-muted">
                  No assignments have been scheduled for this task.
                </p>
              ) : (
                <ul className="mt-2 divide-y divide-slate-100 rounded-xl border border-slate-200">
                  {assignments.data.content.map((assignment) => (
                    <li
                      className="flex flex-wrap items-center justify-between gap-2 px-4 py-3"
                      key={assignment.id}
                    >
                      <span className="text-[13px] font-medium text-slate-700">
                        {assignment.employeeName}
                      </span>
                      <div className="flex items-center gap-3">
                        <span className="text-xs text-slate-500 tabular">
                          {formatShortDate(assignment.scheduledFor)}
                        </span>
                        <StatusBadge status={assignment.status} />
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          )}
        </div>
      </Modal>

      <ConfirmationDialog
        confirmLabel="Archive task"
        description="Archived tasks keep their assignment history and stop appearing in active lists."
        isLoading={archive.isPending}
        onClose={() => setArchiveTarget(null)}
        onConfirm={() => {
          if (archiveTarget) archive.mutate(archiveTarget.id)
        }}
        open={archiveTarget !== null}
        title={archiveTarget ? `Archive "${archiveTarget.title}"?` : 'Archive task'}
      >
        <CheckboxField
          checked
          disabled
          id="archive-hint"
          label="Assignments are preserved"
          description="Employee assignments and recorded time remain available for reporting."
          onChange={() => undefined}
          readOnly
        />
      </ConfirmationDialog>
    </div>
  )
}
