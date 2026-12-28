import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  ArrowRight,
  CalendarCheck2,
  CheckCircle2,
  CheckSquare,
  ClipboardList,
  History,
  ListChecks,
  MessageSquare,
  Pencil,
  Plus,
  RotateCcw,
  UserRoundPlus,
} from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { listEmployees } from '../../api/employees'
import type { AttendanceReportPeriod } from '../../api/reports'
import {
  assignTask,
  completeTaskAssignment,
  createTask,
  listAdminAssignmentComments,
  listAdminExtensionRequests,
  listAdminTabAssignments,
  listTasks,
  sendBackTaskAssignment,
  updateTask,
  type AdminTask,
  type TaskAssignment,
  type TaskAssignmentTab,
  type TaskDefinitionRequest,
  type TaskPriority,
  type TaskRecurrence,
} from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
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
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { TabPanel, Tabs, type TabDefinition } from '../../components/ui/Tabs'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, formatDuration, formatShortDate, todayInputValue } from '../../lib/format'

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

const assignmentTabs: Array<{ id: TaskAssignmentTab; label: string; empty: string }> = [
  {
    id: 'IN_PROGRESS',
    label: 'In Progress',
    empty: 'Nothing is in progress for this period.',
  },
  {
    id: 'PENDING',
    label: 'Pending',
    empty: 'No pending assignments for this period.',
  },
  {
    id: 'EXTENSION_AND_DUE',
    label: 'Extension Requests and Due',
    empty: 'No pending extension requests and nothing overdue.',
  },
]

export default function TaskManagement() {
  const queryClient = useQueryClient()
  const [editingTask, setEditingTask] = useState<AdminTask | null>(null)
  const [taskForm, setTaskForm] = useState(emptyTask)
  const [formOpen, setFormOpen] = useState(false)
  const [assignmentTask, setAssignmentTask] = useState<AdminTask | null>(null)
  const [employeeId, setEmployeeId] = useState('')
  const [scheduledFor, setScheduledFor] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [completeTarget, setCompleteTarget] = useState<AdminTask | null>(null)
  const [sendBackTarget, setSendBackTarget] = useState<TaskAssignment | null>(null)
  const [sendBackNote, setSendBackNote] = useState('')
  const [detailsId, setDetailsId] = useState<number | null>(null)
  const [assignmentTab, setAssignmentTab] = useState<TaskAssignmentTab>('IN_PROGRESS')
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [periodDate, setPeriodDate] = useState(todayInputValue())

  const tasks = useQuery({
    queryKey: ['tasks', 'admin', period, periodDate],
    queryFn: () => listTasks({ period, date: periodDate }),
  })
  const employees = useQuery({
    queryKey: ['employees', 'active', 'task-assignment'],
    queryFn: () => listEmployees({ active: true, size: 100 }),
  })
  const assignments = useQuery({
    queryKey: ['tasks', 'admin-tabs', assignmentTab, period, periodDate],
    queryFn: () =>
      listAdminTabAssignments({ tab: assignmentTab, period, date: periodDate }),
  })
  const pendingExtensions = useQuery({
    queryKey: ['tasks', 'extension-requests', 'PENDING'],
    queryFn: () => listAdminExtensionRequests(0, 100),
    enabled: assignmentTab === 'EXTENSION_AND_DUE',
  })
  const assignmentComments = useQuery({
    queryKey: ['tasks', 'assignment-comments', detailsId],
    queryFn: () => listAdminAssignmentComments(detailsId!),
    enabled: detailsId !== null,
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
      await queryClient.invalidateQueries({ queryKey: ['tasks'] })
    },
    onError: (mutationError: unknown) =>
      setError(responseMessage(mutationError, 'Task could not be saved.')),
  })
  const complete = useMutation({
    mutationFn: (assignmentId: number) => completeTaskAssignment(assignmentId),
    onSuccess: async () => {
      setError(null)
      setNotice('Assignment completed.')
      setCompleteTarget(null)
      await queryClient.invalidateQueries({ queryKey: ['tasks'] })
    },
    onError: (mutationError: unknown) =>
      setError(responseMessage(mutationError, 'The assignment could not be completed.')),
  })
  const sendBack = useMutation({
    mutationFn: () => sendBackTaskAssignment(sendBackTarget!.id, sendBackNote.trim() || null),
    onSuccess: async () => {
      setError(null)
      setNotice('Assignment sent back to the employee.')
      setSendBackTarget(null)
      setSendBackNote('')
      await queryClient.invalidateQueries({ queryKey: ['tasks'] })
    },
    onError: (mutationError: unknown) =>
      setError(responseMessage(mutationError, 'The assignment could not be sent back.')),
  })
  const assign = useMutation({
    mutationFn: () => {
      if (!assignmentTask || !employeeId || !scheduledFor) {
        throw new Error('Choose an employee and scheduled date.')
      }
      return assignTask(assignmentTask.id, { employeeId: Number(employeeId), scheduledFor })
    },
    onSuccess: async () => {
      setError(null)
      setNotice('Task assignment scheduled.')
      setAssignmentTask(null)
      setEmployeeId('')
      setScheduledFor('')
      await queryClient.invalidateQueries({ queryKey: ['tasks'] })
    },
    onError: (mutationError: unknown) =>
      setError(responseMessage(mutationError, 'Assignment could not be scheduled.')),
  })

  function startCreate() {
    setEditingTask(null)
    setTaskForm(emptyTask)
    setFormOpen(true)
    setError(null)
    setNotice(null)
  }

  function startEditing(task: AdminTask) {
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

  if (tasks.isPending || employees.isPending) {
    return <PageLoading label="Loading task management…" />
  }

  const records = tasks.data?.content ?? []
  const tabCounts = assignments.data?.tabCounts
  const tabCount = (value: TaskAssignmentTab): number => {
    if (!tabCounts) return 0
    switch (value) {
      case 'IN_PROGRESS':
        return tabCounts.inProgress
      case 'PENDING':
        return tabCounts.pending
      case 'EXTENSION_AND_DUE':
        return tabCounts.extensionAndDue
    }
  }
  const tabDefinitions: TabDefinition[] = assignmentTabs.map((tab) => ({
    id: tab.id,
    label: tab.label,
    badge: (
      <span className="rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600 tabular">
        {tabCount(tab.id)}
      </span>
    ),
  }))
  const assignmentRows = assignments.data?.content ?? []
  const pendingExtensionAssignmentIds = new Set(
    (pendingExtensions.data?.content ?? [])
      .filter((request) => request.status === 'PENDING')
      .map((request) => request.taskAssignmentId),
  )
  const activeTab = assignmentTabs.find((tab) => tab.id === assignmentTab) ?? assignmentTabs[0]

  return (
    <div>
      <PageHeader
        actions={
          <Button icon={Plus} onClick={startCreate} variant="primary">
            Create task
          </Button>
        }
        description="Create task definitions, schedule one employee per task and review assignments by period."
        eyebrow="Work planning"
        meta={
          <>
            <StatusBadge status="ACTIVE" label={`${records.length} tasks`} />
            <StatusBadge
              status="PENDING"
              label={`${records.filter((task) => task.awaitingAdminCheck).length} waiting for your check`}
            />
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
          detail="In the selected period"
          icon={ListChecks}
          label="Tasks"
          tone="brand"
          value={String(records.length)}
        />
        <DashboardStatCard
          detail="Assigned to an employee"
          icon={ClipboardList}
          label="Assigned"
          tone="info"
          value={String(records.filter((task) => task.assignmentId != null).length)}
        />
        <DashboardStatCard
          detail="Submitted for admin check"
          icon={CheckCircle2}
          label="Waiting for check"
          tone="warning"
          value={String(records.filter((task) => task.awaitingAdminCheck).length)}
        />
        <DashboardStatCard
          detail="High and urgent priority"
          icon={CalendarCheck2}
          label="Needs attention"
          tone="warning"
          value={String(
            records.filter((task) => task.priority === 'HIGH' || task.priority === 'URGENT').length,
          )}
        />
      </section>

      <Card>
        <CardHeader
          description="Every task can be assigned once. Tables are filtered by the selected period."
          icon={ClipboardList}
          title="Tasks"
        />
        <CardBody className="space-y-4">
          <PeriodFilter
            date={periodDate}
            idPrefix="admin-task-period"
            onDateChange={setPeriodDate}
            onPeriodChange={setPeriod}
            period={period}
          />

          {tasks.isPending ? (
            <PageLoading label="Loading tasks…" />
          ) : tasks.isError ? (
            <ErrorState
              description="Tasks could not be loaded. Check your connection and try again."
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
              description="Create a task definition to begin scheduling work."
              icon={CheckSquare}
              title="No tasks yet"
            />
          ) : (
            <DataTable
              caption="Tasks"
              columns={[
                {
                  id: 'task',
                  header: 'Task',
                  cell: (task: AdminTask) => (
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
                  id: 'employee',
                  header: 'Assigned employee',
                  cell: (task: AdminTask) =>
                    task.assignedEmployeeName ? (
                      <div className="whitespace-nowrap text-[12px]">
                        <p className="font-semibold text-ink">{task.assignedEmployeeName}</p>
                        <p className="text-[11px] text-slate-500">
                          {task.assignedEmployeeCode ?? '—'}
                        </p>
                      </div>
                    ) : (
                      <span className="text-[12px] text-slate-400">Unassigned</span>
                    ),
                },
                {
                  id: 'status',
                  header: 'Status',
                  cell: (task: AdminTask) => (
                    <div className="flex flex-wrap items-center gap-1.5">
                      {task.assignmentStatus && (
                        <StatusBadge status={task.assignmentStatus} />
                      )}
                      {task.awaitingAdminCheck && (
                        <Badge tone="warning">Waiting for your check</Badge>
                      )}
                      {task.completed && <Badge tone="success">Completed</Badge>}
                    </div>
                  ),
                },
                {
                  id: 'priority',
                  header: 'Priority',
                  cell: (task: AdminTask) => <StatusBadge status={task.priority} />,
                },
                {
                  id: 'window',
                  header: 'Schedule window',
                  cell: (task: AdminTask) => (
                    <div className="whitespace-nowrap text-[12px] leading-5 text-slate-600">
                      <p>{task.startsOn ? formatShortDate(task.startsOn) : 'No start date'}</p>
                      <p className="text-[11px] text-slate-400">
                        {task.dueOn ? `Due ${formatShortDate(task.dueOn)}` : 'No due date'}
                      </p>
                    </div>
                  ),
                },
                {
                  id: 'actions',
                  header: <span className="sr-only">Actions</span>,
                  className: 'text-right',
                  headerClassName: 'text-right',
                  cell: (task: AdminTask) => (
                    <div className="flex flex-wrap justify-end gap-1">
                      <Button icon={Pencil} onClick={() => startEditing(task)} size="sm" variant="ghost">
                        Edit
                      </Button>
                      {task.assignmentId === null && (
                        <Button
                          icon={UserRoundPlus}
                          onClick={() => {
                            setAssignmentTask(task)
                            setError(null)
                            setNotice(null)
                          }}
                          size="sm"
                          variant="secondary"
                        >
                          Assign
                        </Button>
                      )}
                      {task.assignmentId !== null &&
                        !task.completed &&
                        (task.awaitingAdminCheck ||
                          task.assignmentStatus === 'TODO' ||
                          task.assignmentStatus === 'IN_PROGRESS') && (
                          <Button
                            icon={CheckCircle2}
                            onClick={() => setCompleteTarget(task)}
                            size="sm"
                            variant="success"
                          >
                            Complete
                          </Button>
                        )}
                    </div>
                  ),
                },
              ]}
              data={records}
              emptyDescription="No tasks for the selected period."
              emptyTitle="No tasks"
              getRowKey={(task) => task.id}
              minWidthClassName="min-w-[980px]"
            />
          )}
        </CardBody>
      </Card>

      <Card className="mt-5">
        <CardHeader
          description="Server-filtered assignment tabs for the selected period."
          icon={ListChecks}
          title="Assignment review"
        />
        <CardBody className="space-y-4">
          <Tabs
            ariaLabel="Assignment tabs"
            onChange={(id) => {
              setAssignmentTab(id as TaskAssignmentTab)
              setDetailsId(null)
            }}
            tabs={tabDefinitions}
            value={assignmentTab}
          />

          <TabPanel id={assignmentTab}>
            {assignments.isPending ? (
              <PageLoading label="Loading assignments…" />
            ) : assignments.isError ? (
              <ErrorState
                description="Task assignments could not be loaded. Check your connection and try again."
                onRetry={() => void assignments.refetch()}
                retryLabel="Retry"
                title="Assignments unavailable"
              />
            ) : assignmentRows.length === 0 ? (
              <EmptyState
                description={activeTab.empty}
                icon={CheckSquare}
                title={`No ${activeTab.label} assignments`}
              />
            ) : (
              <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
                {assignmentRows.map((assignment) => {
                  const waiting = assignment.waitingForAdmin === true
                  const detailsOpen = detailsId === assignment.id
                  const hasPendingExtension = pendingExtensionAssignmentIds.has(assignment.id)
                  return (
                    <li className="px-4 py-3" key={assignment.id}>
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-[13px] font-semibold text-ink">
                              {assignment.taskTitleSnapshot}
                            </p>
                            <StatusBadge status={assignment.status} />
                            {waiting && <Badge tone="warning">Waiting for your check</Badge>}
                            {assignmentTab === 'EXTENSION_AND_DUE' && hasPendingExtension && (
                              <Badge tone="warning">Pending extension</Badge>
                            )}
                            {assignment.overdue && <Badge tone="danger">Overdue</Badge>}
                          </div>
                          <p className="mt-1 text-[12px] text-slate-600">
                            {assignment.employeeName} · scheduled{' '}
                            {formatShortDate(assignment.scheduledFor)}
                            {assignment.effectiveDueOn
                              ? ` · due ${formatShortDate(assignment.effectiveDueOn)}`
                              : assignment.dueOn
                                ? ` · due ${formatShortDate(assignment.dueOn)}`
                                : ''}
                            {' · '}
                            <span className="font-semibold tabular">
                              {formatDuration(assignment.totalWorkedSeconds)}
                            </span>{' '}
                            tracked
                          </p>
                          {assignment.description && (
                            <p className="mt-1 line-clamp-2 max-w-xl text-[11px] leading-4 text-slate-500">
                              {assignment.description}
                            </p>
                          )}
                          {assignment.adminNote && (
                            <p className="mt-1 text-[11px] leading-4 text-amber-700">
                              Admin note: {assignment.adminNote}
                            </p>
                          )}
                        </div>
                        <div className="flex flex-wrap items-center justify-end gap-1">
                          {waiting && (
                            <>
                              <Button
                                icon={CheckCircle2}
                                isLoading={
                                  complete.isPending && complete.variables === assignment.id
                                }
                                onClick={() => complete.mutate(assignment.id)}
                                size="sm"
                                variant="success"
                              >
                                Complete
                              </Button>
                              <Button
                                icon={RotateCcw}
                                onClick={() => {
                                  setSendBackTarget(assignment)
                                  setSendBackNote('')
                                }}
                                size="sm"
                                variant="secondary"
                              >
                                Send back
                              </Button>
                            </>
                          )}
                          <Button
                            icon={History}
                            onClick={() => setDetailsId(detailsOpen ? null : assignment.id)}
                            size="sm"
                            variant="ghost"
                          >
                            {detailsOpen ? 'Hide details' : 'Details'}
                          </Button>
                          {assignmentTab === 'EXTENSION_AND_DUE' && hasPendingExtension && (
                            <LinkButton
                              icon={ArrowRight}
                              size="sm"
                              to="/approvals"
                              variant="secondary"
                            >
                              Approvals
                            </LinkButton>
                          )}
                        </div>
                      </div>

                      {detailsOpen && (
                        <div className="mt-3 rounded-xl bg-slate-50 p-3 text-[12px] leading-5 text-slate-600">
                          <dl className="grid gap-2 sm:grid-cols-2">
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Project
                              </dt>
                              <dd>{assignment.projectName ?? 'No project'}</dd>
                            </div>
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Priority
                              </dt>
                              <dd>
                                <StatusBadge status={assignment.priority} />
                              </dd>
                            </div>
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Scheduled
                              </dt>
                              <dd>{formatShortDate(assignment.scheduledFor)}</dd>
                            </div>
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Due
                              </dt>
                              <dd>
                                {assignment.effectiveDueOn
                                  ? formatShortDate(assignment.effectiveDueOn)
                                  : assignment.dueOn
                                    ? formatShortDate(assignment.dueOn)
                                    : 'No due date'}
                              </dd>
                            </div>
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Total time
                              </dt>
                              <dd className="font-semibold tabular">
                                {formatDuration(assignment.totalWorkedSeconds)}
                              </dd>
                            </div>
                            <div>
                              <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                                Admin note
                              </dt>
                              <dd>{assignment.adminNote ?? 'None'}</dd>
                            </div>
                          </dl>

                          <div className="mt-3 border-t border-slate-200 pt-3">
                            <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                              <MessageSquare aria-hidden="true" className="size-3.5" />
                              Comments
                            </p>
                            {assignmentComments.isPending ? (
                              <p className="mt-1 text-[12px] text-slate-500" role="status">
                                Loading comments…
                              </p>
                            ) : assignmentComments.isError ? (
                              <p className="mt-1 text-[12px] text-red-700" role="alert">
                                Comments could not be loaded.
                              </p>
                            ) : (assignmentComments.data?.content.length ?? 0) === 0 ? (
                              <p className="mt-1 text-[12px] text-slate-500">No comments recorded.</p>
                            ) : (
                              <ul className="mt-1 space-y-1.5">
                                {assignmentComments.data?.content.map((comment) => (
                                  <li key={comment.id}>
                                    <span className="font-semibold text-slate-700">
                                      {comment.employeeName}
                                    </span>{' '}
                                    <span className="text-[11px] text-slate-400">
                                      {formatDateTime(comment.createdAtUtc)}
                                    </span>
                                    <p>{comment.commentText}</p>
                                  </li>
                                ))}
                              </ul>
                            )}
                          </div>
                        </div>
                      )}
                    </li>
                  )
                })}
              </ul>
            )}
          </TabPanel>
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
              hint="Recurrence is descriptive metadata."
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
          setAssignmentTask(null)
          setEmployeeId('')
          setScheduledFor('')
        }}
        open={assignmentTask !== null}
        size="lg"
        title="Schedule assignment"
      >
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
      </Modal>

      <ConfirmationDialog
        confirmLabel="Complete task"
        description="Completing a task finalizes it. It will appear in the read-only Completed list."
        isLoading={complete.isPending}
        onClose={() => setCompleteTarget(null)}
        onConfirm={() => {
          if (completeTarget?.assignmentId) complete.mutate(completeTarget.assignmentId)
        }}
        open={completeTarget !== null}
        title={
          completeTarget
            ? `Complete "${completeTarget.title}"?`
            : 'Complete task'
        }
        tone="primary"
      >
        <CheckboxField
          checked
          disabled
          id="complete-hint"
          label="Final action"
          description="The completed task can no longer be edited or reassigned."
          onChange={() => undefined}
          readOnly
        />
      </ConfirmationDialog>

      <Modal
        description={
          sendBackTarget
            ? `Return "${sendBackTarget.taskTitleSnapshot}" to the employee's pending work.`
            : undefined
        }
        footer={
          <>
            <Button onClick={() => setSendBackTarget(null)} variant="secondary">
              Cancel
            </Button>
            <Button
              icon={RotateCcw}
              isLoading={sendBack.isPending}
              onClick={() => sendBack.mutate()}
              variant="primary"
            >
              Send back
            </Button>
          </>
        }
        onClose={() => setSendBackTarget(null)}
        open={sendBackTarget !== null}
        size="sm"
        title="Send task back"
      >
        <TextareaField
          data-autofocus
          hint="The employee sees this note with the returned task."
          id="send-back-note"
          label="Note (optional)"
          maxLength={1000}
          onChange={(event) => setSendBackNote(event.target.value)}
          value={sendBackNote}
        />
      </Modal>
    </div>
  )
}
