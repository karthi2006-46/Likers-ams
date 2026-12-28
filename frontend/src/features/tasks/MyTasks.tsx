import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  AlertTriangle,
  CheckCircle2,
  CheckSquare,
  Clock3,
  History,
  MessageSquare,
  Play,
  Square,
  Timer,
} from 'lucide-react'
import { useState } from 'react'
import { getTodayAttendance } from '../../api/attendance'
import type { AttendanceReportPeriod } from '../../api/reports'
import {
  getActiveTaskTimer,
  listAssignmentTimers,
  listMyAssignmentComments,
  listMyExtensionRequests,
  listMyTaskAssignmentsFiltered,
  requestTaskExtension,
  startTaskTimer,
  stopTaskTimer,
  updateMyTaskStatus,
  type TaskAssignment,
  type TaskAssignmentTab,
} from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DateField, TextareaField } from '../../components/ui/Form'
import { ConfirmationDialog, Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { TabPanel, Tabs, type TabDefinition } from '../../components/ui/Tabs'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import {
  formatDateTime,
  formatDuration,
  formatShortDate,
  formatTimestamp,
  todayInputValue,
} from '../../lib/format'
import { useLiveSeconds } from '../../lib/serverTime'

const assignmentTabs: Array<{ id: TaskAssignmentTab; label: string; empty: string }> = [
  {
    id: 'IN_PROGRESS',
    label: 'In Progress',
    empty: 'Nothing is in progress for this period.',
  },
  {
    id: 'EXTENSION_AND_DUE',
    label: 'Extension Requests and Due',
    empty: 'No pending extension requests and nothing overdue.',
  },
  {
    id: 'PENDING',
    label: 'Pending',
    empty: 'No pending assignments for this period.',
  },
]

function isWaitingForAdmin(task: TaskAssignment): boolean {
  return task.waitingForAdmin === true || (task.status === 'DONE' && !task.completedAtUtc)
}

function isCompleted(task: TaskAssignment): boolean {
  return task.completedAtUtc != null
}

function shiftIsoDate(value: string, days: number): string {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(Date.UTC(year, month - 1, day + days)).toISOString().slice(0, 10)
}

function daysBetweenIso(from: string, to: string): number {
  const start = Date.parse(`${from}T00:00:00Z`)
  const end = Date.parse(`${to}T00:00:00Z`)
  if (Number.isNaN(start) || Number.isNaN(end)) return 0
  return Math.round((end - start) / 86_400_000)
}

export default function MyTasks() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [tab, setTab] = useState<TaskAssignmentTab>('IN_PROGRESS')
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [periodDate, setPeriodDate] = useState(todayInputValue())
  const [doneTarget, setDoneTarget] = useState<TaskAssignment | null>(null)
  const [extensionTask, setExtensionTask] = useState<TaskAssignment | null>(null)
  const [extensionDueDate, setExtensionDueDate] = useState('')
  const [extensionReason, setExtensionReason] = useState('')
  const [detailsTask, setDetailsTask] = useState<TaskAssignment | null>(null)
  const [timersTask, setTimersTask] = useState<TaskAssignment | null>(null)

  const attendance = useQuery({
    queryKey: ['attendance', 'today'],
    queryFn: getTodayAttendance,
  })
  const tasks = useQuery({
    queryKey: ['tasks', 'mine', tab, period, periodDate],
    queryFn: () => listMyTaskAssignmentsFiltered({ tab, period, date: periodDate }),
  })
  const timer = useQuery({
    queryKey: ['task-timer', 'active'],
    queryFn: getActiveTaskTimer,
  })
  const extensions = useQuery({
    queryKey: ['tasks', 'extensions'],
    queryFn: listMyExtensionRequests,
  })
  const timers = useQuery({
    queryKey: ['tasks', 'timers', timersTask?.id],
    queryFn: () => listAssignmentTimers(timersTask!.id),
    enabled: timersTask != null,
  })
  const comments = useQuery({
    queryKey: ['tasks', 'my-comments', detailsTask?.id],
    queryFn: () => listMyAssignmentComments(detailsTask!.id),
    enabled: detailsTask != null,
  })

  const liveTimerSeconds = useLiveSeconds(timer.data?.durationSeconds ?? 0, timer.data != null)
  const timezone = attendance.data?.timezoneId

  const statusChange = useMutation({
    mutationFn: ({ id, status }: { id: number; status: 'DONE' }) =>
      updateMyTaskStatus(id, status),
    onSuccess: async (updated) => {
      setDoneTarget(null)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] }),
        queryClient.invalidateQueries({ queryKey: ['task-timer', 'active'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'timers'] }),
      ])
      toast({
        title: 'Task marked as done',
        description: `${updated.taskTitleSnapshot} is waiting for the admin check.`,
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Task could not be marked as done',
        description: responseMessage(error, 'Refresh the task list and try again.'),
        tone: 'error',
      })
    },
  })

  const timerChange = useMutation({
    mutationFn: async ({ assignmentId }: { assignmentId?: number }) => {
      if (assignmentId !== undefined) return startTaskTimer(assignmentId)
      if (!timer.data) throw new Error('There is no active task timer to stop.')
      return stopTaskTimer(timer.data.id)
    },
    onSuccess: async (result) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['task-timer', 'active'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'timers'] }),
      ])
      toast({
        title: result.endedAtUtc ? 'Timer stopped' : 'Timer started',
        description: result.endedAtUtc
          ? `Recorded time saved${result.endReasonLabel ? ` · ${result.endReasonLabel}` : ''}.`
          : 'Time is now tracked for the selected assignment.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Timer action failed',
        description: responseMessage(
          error,
          'You can only track a timer while working, with no other timer active.',
        ),
        tone: 'error',
      })
    },
  })

  const requestedDays =
    extensionTask && extensionDueDate
      ? daysBetweenIso(
          extensionTask.effectiveDueOn ?? extensionTask.dueOn ?? '',
          extensionDueDate,
        )
      : 0
  const extensionRequest = useMutation({
    mutationFn: () =>
      requestTaskExtension(extensionTask!.id, {
        requestedDays,
        reason: extensionReason,
      }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['tasks', 'extensions'] }),
        queryClient.invalidateQueries({ queryKey: ['tasks', 'mine'] }),
      ])
      setExtensionTask(null)
      setExtensionReason('')
      setExtensionDueDate('')
      toast({
        title: 'Extension requested',
        description: 'An administrator will review the request.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Extension could not be requested',
        description: responseMessage(error, 'Only an overdue assignment can be extended.'),
        tone: 'error',
      })
    },
  })

  function openExtension(task: TaskAssignment) {
    const due = task.effectiveDueOn ?? task.dueOn
    setExtensionTask(task)
    setExtensionDueDate(due ? shiftIsoDate(due, 1) : '')
    setExtensionReason('')
  }

  const records = tasks.data?.content ?? []
  const tabCounts = tasks.data?.tabCounts
  const tabCount = (value: TaskAssignmentTab): number => {
    if (!tabCounts) return 0
    switch (value) {
      case 'IN_PROGRESS':
        return tabCounts.inProgress
      case 'EXTENSION_AND_DUE':
        return tabCounts.extensionAndDue
      case 'PENDING':
        return tabCounts.pending
    }
  }
  const tabDefinitions: TabDefinition[] = assignmentTabs.map((item) => ({
    id: item.id,
    label: item.label,
    badge: (
      <span className="rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-600 tabular">
        {tabCount(item.id)}
      </span>
    ),
  }))
  const activeTab = assignmentTabs.find((item) => item.id === tab) ?? assignmentTabs[0]
  const pendingExtensionIds = new Set(
    (extensions.data?.content ?? [])
      .filter((request) => request.status === 'PENDING')
      .map((request) => request.taskAssignmentId),
  )
  const canStartTimer = attendance.data?.state === 'WORKING' && !timer.data
  const currentExtensionDue = extensionTask
    ? (extensionTask.effectiveDueOn ?? extensionTask.dueOn)
    : null

  return (
    <div>
      <PageHeader
        actions={
          timer.data ? (
            <Button icon={Square} onClick={() => timerChange.mutate({})} variant="secondary">
              Stop active timer
            </Button>
          ) : undefined
        }
        description="Work assigned to you, with tabs, timers, completion and extension requests recorded against the same attendance session."
        eyebrow="My work"
        meta={
          <>
            <StatusBadge
              status={attendance.data?.state ?? 'NOT_STARTED'}
              label={`Attendance · ${(attendance.data?.state ?? 'NOT_STARTED').replaceAll('_', ' ').toLowerCase()}`}
            />
            {timer.data && <StatusBadge status="IN_PROGRESS" label="Timer running" />}
          </>
        }
        title="My tasks"
      />

      {timer.data && (
        <section
          aria-label="Active task timer"
          className="mb-5 flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-brand-200 bg-gradient-to-r from-brand-50 via-white to-white px-5 py-4 shadow-card"
        >
          <div className="flex items-start gap-3">
            <span className="inline-flex size-10 items-center justify-center rounded-xl bg-white text-brand-600 ring-1 ring-inset ring-brand-200">
              <Timer aria-hidden="true" className="size-5" />
            </span>
            <div>
              <p className="text-sm font-semibold text-ink">Task timer active</p>
              <p className="mt-0.5 text-[13px] text-muted">
                Assignment #{timer.data.taskAssignmentId} ·{' '}
                <span className="font-semibold text-brand-700 tabular">
                  {formatDuration(liveTimerSeconds)}
                </span>{' '}
                tracked · started {formatTimestamp(timer.data.startedAtUtc, timezone)}
              </p>
            </div>
          </div>
          <Button
            isLoading={timerChange.isPending}
            onClick={() => timerChange.mutate({})}
            variant="primary"
          >
            Stop timer
          </Button>
        </section>
      )}

      <Card>
        <CardHeader
          description="Every tab and period is filtered by the server for your account only."
          icon={CheckSquare}
          title="My assignments"
        />
        <CardBody className="space-y-4">
          <PeriodFilter
            date={periodDate}
            idPrefix="my-task-period"
            onDateChange={setPeriodDate}
            onPeriodChange={setPeriod}
            period={period}
          />

          <Tabs
            ariaLabel="My assignment tabs"
            onChange={(id) => setTab(id as TaskAssignmentTab)}
            tabs={tabDefinitions}
            value={tab}
          />

          <TabPanel id={tab}>
            {tasks.isPending ? (
              <PageLoading label="Loading your tasks…" />
            ) : tasks.isError ? (
              <ErrorState
                description="Your task assignments could not be loaded. Check your connection and try again."
                onRetry={() => void tasks.refetch()}
                title="Tasks unavailable"
              />
            ) : records.length === 0 ? (
              <EmptyState
                description={activeTab.empty}
                icon={CheckSquare}
                title={`No ${activeTab.label} assignments`}
              />
            ) : (
              <ul className="space-y-3">
                {records.map((task) => {
                  const waiting = isWaitingForAdmin(task)
                  const completed = isCompleted(task)
                  const running = timer.data?.taskAssignmentId === task.id
                  const actionable = !waiting && !completed
                  const sentBack = task.status === 'TODO' && Boolean(task.adminNote)
                  const hasPendingExtension = pendingExtensionIds.has(task.id)
                  return (
                    <li
                      className="rounded-xl border border-slate-200 px-4 py-3"
                      key={task.id}
                    >
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <p className="text-[13px] font-semibold text-ink">
                              {task.taskTitleSnapshot}
                            </p>
                            <StatusBadge status={task.status} />
                            {waiting && <Badge tone="warning">Waiting for admin check</Badge>}
                            {completed && <Badge tone="success">Completed</Badge>}
                            {sentBack && <Badge tone="warning">Sent back</Badge>}
                            {hasPendingExtension && (
                              <Badge tone="warning">Extension pending</Badge>
                            )}
                            {task.overdue && actionable && (
                              <Badge tone="danger">Overdue</Badge>
                            )}
                          </div>
                          <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-[12px] text-slate-600">
                            <span>{task.projectName ?? 'No project'}</span>
                            <span>· scheduled {formatShortDate(task.scheduledFor)}</span>
                            {task.effectiveDueOn ?? task.dueOn ? (
                              <span>
                                · due {formatShortDate(task.effectiveDueOn ?? task.dueOn!)}
                              </span>
                            ) : null}
                            <span>·</span>
                            <StatusBadge status={task.priority} />
                            <span>
                              ·{' '}
                              <span className="font-semibold tabular">
                                {formatDuration(task.totalWorkedSeconds)}
                              </span>{' '}
                              tracked
                            </span>
                          </p>
                          {task.description && (
                            <p className="mt-1 line-clamp-2 max-w-xl text-[11px] leading-4 text-slate-500">
                              {task.description}
                            </p>
                          )}
                          {task.adminNote && (
                            <p className="mt-1 text-[11px] leading-4 text-amber-700">
                              Admin note: {task.adminNote}
                            </p>
                          )}
                        </div>

                        <div className="flex flex-wrap items-center justify-end gap-1">
                          {actionable && (
                            <>
                              {running ? (
                                <Button
                                  icon={Square}
                                  onClick={() => timerChange.mutate({})}
                                  size="sm"
                                  variant="secondary"
                                >
                                  Stop
                                </Button>
                              ) : (
                                !task.overdue && (
                                  <Button
                                    disabled={!canStartTimer || timerChange.isPending}
                                    icon={Play}
                                    onClick={() =>
                                      timerChange.mutate({ assignmentId: task.id })
                                    }
                                    size="sm"
                                    variant="secondary"
                                  >
                                    Start
                                  </Button>
                                )
                              )}
                              {(task.status === 'TODO' || task.status === 'IN_PROGRESS') && (
                                <Button
                                  icon={CheckCircle2}
                                  onClick={() => setDoneTarget(task)}
                                  size="sm"
                                  variant="ghost"
                                >
                                  Mark as done
                                </Button>
                              )}
                              {task.overdue && (
                                <Button
                                  icon={AlertTriangle}
                                  onClick={() => openExtension(task)}
                                  size="sm"
                                  variant="ghost"
                                >
                                  Request extension
                                </Button>
                              )}
                            </>
                          )}
                          <Button
                            icon={History}
                            onClick={() => setDetailsTask(task)}
                            size="sm"
                            variant="ghost"
                          >
                            Details
                          </Button>
                          {!completed && (
                            <Button
                              icon={Timer}
                              onClick={() => setTimersTask(task)}
                              size="sm"
                              variant="ghost"
                            >
                              Timers
                            </Button>
                          )}
                        </div>
                      </div>
                    </li>
                  )
                })}
              </ul>
            )}
          </TabPanel>
        </CardBody>
      </Card>

      <Card className="mt-5">
        <CardHeader
          description="Requested due-date extensions and their outcome."
          icon={Clock3}
          title="My extension requests"
        />
        <CardBody>
          {extensions.isPending ? (
            <p className="py-4 text-center text-sm text-muted" role="status">
              Loading extension requests…
            </p>
          ) : extensions.isError ? (
            <ErrorState
              description="Extension requests could not be loaded."
              onRetry={() => void extensions.refetch()}
              title="Extensions unavailable"
            />
          ) : (extensions.data?.content.length ?? 0) === 0 ? (
            <p className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-sm text-muted">
              No extension requests yet. Overdue tasks can request one.
            </p>
          ) : (
            <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
              {extensions.data?.content.map((extension) => (
                <li
                  className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
                  key={extension.id}
                >
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <p className="text-[13px] font-semibold text-ink">
                        Assignment #{extension.taskAssignmentId}
                      </p>
                      <StatusBadge status={extension.status} />
                      <span className="text-[11px] text-slate-500">
                        {extension.requestedDays} day
                        {extension.requestedDays === 1 ? '' : 's'} requested
                        {extension.approvedDays != null
                          ? ` · ${extension.approvedDays} approved`
                          : ''}
                      </span>
                    </div>
                    <p className="mt-1 text-[12px] text-slate-600">{extension.reason}</p>
                    {extension.reviewerReason && (
                      <p className="mt-1 text-[11px] text-slate-500">
                        Reviewer: {extension.reviewerReason}
                      </p>
                    )}
                  </div>
                  {extension.effectiveDueOn && (
                    <span className="text-[11px] font-medium text-slate-500">
                      Due {formatShortDate(extension.effectiveDueOn)}
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
        </CardBody>
      </Card>

      <ConfirmationDialog
        confirmLabel="Mark as done"
        description="Your running timer is stopped and the task goes to an admin for a check. You cannot start it again until it is completed or sent back."
        isLoading={statusChange.isPending}
        onClose={() => setDoneTarget(null)}
        onConfirm={() => {
          if (doneTarget) statusChange.mutate({ id: doneTarget.id, status: 'DONE' })
        }}
        open={doneTarget !== null}
        title={doneTarget ? `Mark "${doneTarget.taskTitleSnapshot}" as done?` : 'Mark task as done'}
        tone="primary"
      />

      <Modal
        description={
          extensionTask
            ? `${extensionTask.taskTitleSnapshot} · currently due ${
                currentExtensionDue ? formatShortDate(currentExtensionDue) : 'not set'
              }.`
            : undefined
        }
        footer={
          <>
            <Button onClick={() => setExtensionTask(null)} variant="secondary">
              Close
            </Button>
            <Button
              disabled={
                !extensionReason.trim() || requestedDays < 1 || !extensionDueDate
              }
              isLoading={extensionRequest.isPending}
              onClick={() => extensionRequest.mutate()}
              variant="primary"
            >
              Send request
            </Button>
          </>
        }
        onClose={() => setExtensionTask(null)}
        open={extensionTask !== null}
        size="sm"
        title="Request a due-date extension"
      >
        <div className="space-y-4">
          <DateField
            hint="The backend receives this as the number of calendar days requested."
            id="extension-new-due"
            label="New due date"
            min={currentExtensionDue ? shiftIsoDate(currentExtensionDue, 1) : undefined}
            onChange={(event) => setExtensionDueDate(event.target.value)}
            value={extensionDueDate}
          />
          <p className="text-[12px] text-slate-500" role="status">
            {requestedDays >= 1
              ? `Requests ${requestedDays} extra day${requestedDays === 1 ? '' : 's'}.`
              : 'Choose a date after the current due date.'}
          </p>
          <TextareaField
            id="extension-reason"
            label="Reason"
            onChange={(event) => setExtensionReason(event.target.value)}
            required
            value={extensionReason}
          />
        </div>
      </Modal>

      <Modal
        onClose={() => setDetailsTask(null)}
        open={detailsTask !== null}
        size="md"
        title="Task details"
      >
        {detailsTask && (
          <div className="space-y-4 text-[13px] text-slate-600">
            <div>
              <p className="font-semibold text-ink">{detailsTask.taskTitleSnapshot}</p>
              <div className="mt-1 flex flex-wrap items-center gap-2">
                <StatusBadge status={detailsTask.status} />
                {isWaitingForAdmin(detailsTask) && (
                  <Badge tone="warning">Waiting for admin check</Badge>
                )}
                {isCompleted(detailsTask) && <Badge tone="success">Completed</Badge>}
                {detailsTask.overdue && <Badge tone="danger">Overdue</Badge>}
              </div>
            </div>

            {detailsTask.description && <p>{detailsTask.description}</p>}

            <dl className="grid gap-2 sm:grid-cols-2">
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Project
                </dt>
                <dd>{detailsTask.projectName ?? 'No project'}</dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Priority
                </dt>
                <dd>
                  <StatusBadge status={detailsTask.priority} />
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Scheduled
                </dt>
                <dd>{formatShortDate(detailsTask.scheduledFor)}</dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Due
                </dt>
                <dd>
                  {detailsTask.effectiveDueOn ?? detailsTask.dueOn
                    ? formatShortDate((detailsTask.effectiveDueOn ?? detailsTask.dueOn)!)
                    : 'No due date'}
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Total time
                </dt>
                <dd className="font-semibold tabular">
                  {formatDuration(detailsTask.totalWorkedSeconds)}
                </dd>
              </div>
              <div>
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  {isCompleted(detailsTask) ? 'Completed' : 'Last updated'}
                </dt>
                <dd>
                  {isCompleted(detailsTask)
                    ? formatDateTime(detailsTask.completedAtUtc ?? null)
                    : formatDateTime(detailsTask.updatedAtUtc)}
                  {isCompleted(detailsTask) &&
                    (detailsTask.completedBy
                      ? ` by #${detailsTask.completedBy}`
                      : ' · no admin recorded')}
                </dd>
              </div>
              <div className="sm:col-span-2">
                <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                  Admin note
                </dt>
                <dd>{detailsTask.adminNote ?? 'None'}</dd>
              </div>
            </dl>

            <div className="border-t border-slate-100 pt-3">
              <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
                <MessageSquare aria-hidden="true" className="size-3.5" />
                Comments
              </p>
              {comments.isPending ? (
                <p className="mt-1 text-[12px] text-slate-500" role="status">
                  Loading comments…
                </p>
              ) : comments.isError ? (
                <p className="mt-1 text-[12px] text-red-700" role="alert">
                  Comments could not be loaded.
                </p>
              ) : (comments.data?.content.length ?? 0) === 0 ? (
                <p className="mt-1 text-[12px] text-slate-500">No comments recorded.</p>
              ) : (
                <ul className="mt-1 space-y-1.5">
                  {comments.data?.content.map((comment) => (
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
      </Modal>

      <Modal
        onClose={() => setTimersTask(null)}
        open={timersTask !== null}
        size="md"
        title="Task timer history"
      >
        {timers.isPending ? (
          <p className="py-4 text-center text-sm text-muted" role="status">
            Loading timers…
          </p>
        ) : timers.isError ? (
          <ErrorState
            description="Timers could not be loaded."
            onRetry={() => void timers.refetch()}
            title="Timers unavailable"
          />
        ) : (timers.data?.content.length ?? 0) === 0 ? (
          <p className="rounded-xl border border-dashed border-slate-200 px-4 py-8 text-center text-sm text-muted">
            No timers recorded for this task.
          </p>
        ) : (
          <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200">
            {timers.data?.content.map((item) => (
              <li
                className="flex flex-wrap items-center justify-between gap-3 px-4 py-3"
                key={item.id}
              >
                <div>
                  <p className="text-[13px] font-semibold text-ink tabular">
                    {formatDuration(item.durationSeconds)}
                  </p>
                  <p className="text-[11px] text-slate-500">
                    {formatTimestamp(item.startedAtUtc, timezone)} –{' '}
                    {item.endedAtUtc ? formatTimestamp(item.endedAtUtc, timezone) : 'running'}
                  </p>
                </div>
                <span className="text-[11px] font-medium text-slate-500">
                  {item.endReasonLabel ??
                    (item.endReason
                      ? item.endReason.replaceAll('_', ' ').toLowerCase()
                      : '')}
                </span>
              </li>
            ))}
          </ul>
        )}
      </Modal>
    </div>
  )
}
