import { apiClient } from './client'
import type { AttendanceReportPeriod } from './reports'

export type TaskAssignmentStatus =
  | 'TODO'
  | 'IN_PROGRESS'
  | 'ON_HOLD'
  | 'DONE'
  | 'CANCELLED'
  | 'BLOCKED'

export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'
export type TaskRecurrence = 'NONE' | 'DAILY' | 'WEEKLY'

export interface TaskDefinition {
  id: number
  title: string
  description: string | null
  projectName: string | null
  priority: TaskPriority
  recurrence: TaskRecurrence
  startsOn: string | null
  dueOn: string | null
  archived: boolean
  createdBy: number
  createdAtUtc: string
  updatedAtUtc: string
}

export interface TaskDefinitionRequest {
  title: string
  description: string | null
  projectName: string | null
  priority: TaskPriority
  recurrence: TaskRecurrence
  startsOn: string | null
  dueOn: string | null
}

export interface AdminTask extends TaskDefinition {
  assignmentId: number | null
  assignedEmployeeId: number | null
  assignedEmployeeName: string | null
  assignedEmployeeCode: string | null
  assignmentStatus: TaskAssignmentStatus | null
  awaitingAdminCheck: boolean
  completed: boolean
}

export interface AdminTaskPage {
  content: AdminTask[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface CompletedTaskExtension {
  id: number
  status: TaskExtensionStatus
  reason: string
  reviewerReason: string | null
  requestedAtUtc: string
  reviewedAtUtc: string | null
}

export interface CompletedTask {
  assignmentId: number
  taskId: number
  taskTitleSnapshot: string
  archived: boolean
  assignedEmployeeId: number
  assignedEmployeeName: string
  assignedEmployeeCode: string
  dueOn: string | null
  effectiveDueOn: string | null
  completedAtUtc: string
  completedBy: number | null
  completedByName: string | null
  totalWorkedSeconds: number
  adminNote: string | null
  extensionRequests: CompletedTaskExtension[]
}

export interface CompletedTaskPage {
  content: CompletedTask[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface TaskDefinitionPage {
  content: TaskDefinition[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface TaskAssignment {
  id: number
  taskId: number
  taskTitleSnapshot: string
  description: string | null
  projectName: string | null
  priority: TaskPriority
  dueOn: string | null
  employeeId: number
  employeeName: string
  scheduledFor: string
  status: TaskAssignmentStatus
  assignedBy: number
  assignedAtUtc: string
  updatedAtUtc: string
  effectiveDueOn: string | null
  overdue: boolean
  totalWorkedSeconds: number
  completedAtUtc?: string | null
  completedBy?: number | null
  adminNote?: string | null
  waitingForAdmin?: boolean
}

export type TaskAssignmentTab = 'IN_PROGRESS' | 'EXTENSION_AND_DUE' | 'PENDING'

export interface TaskAssignmentTabCounts {
  inProgress: number
  extensionAndDue: number
  pending: number
}

export interface TaskAssignmentPage {
  content: TaskAssignment[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  tabCounts?: TaskAssignmentTabCounts
}

export interface TaskAssignmentFilters {
  tab?: TaskAssignmentTab
  period?: AttendanceReportPeriod
  date?: string
}

export interface AdminTaskFilters {
  period?: AttendanceReportPeriod
  date?: string
}

/** Self-service read-only completed assignment DTOs (no other users' ids or names). */
export interface EmployeeCompletedExtension {
  status: TaskExtensionStatus
  reason: string
  reviewerReason: string | null
  requestedAtUtc: string
  reviewedAtUtc: string | null
}

export interface EmployeeCompletedTask {
  assignmentId: number
  taskTitle: string
  description: string | null
  projectName: string | null
  priority: TaskPriority
  dueOn: string | null
  completedAtUtc: string
  completedByName: string | null
  adminNote: string | null
  totalWorkedSeconds: number
  archived: boolean
  extensionRequests: EmployeeCompletedExtension[]
}

export interface EmployeeCompletedTaskPage {
  content: EmployeeCompletedTask[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface EmployeeCompletedTaskDetails {
  task: EmployeeCompletedTask
  comments: Array<{
    commentText: string
    createdAtUtc: string
  }>
  timerSegments: Array<{
    startedAtUtc: string
    endedAtUtc: string | null
    durationSeconds: number
  }>
}

export async function listMyCompletedTasks(
  filters: AdminTaskFilters = {},
): Promise<EmployeeCompletedTaskPage> {
  const { data } = await apiClient.get<EmployeeCompletedTaskPage>('/employee/tasks/completed', {
    params: { page: 0, size: 100, ...filters },
  })
  return data
}

export async function getMyCompletedTaskDetails(
  assignmentId: number,
): Promise<EmployeeCompletedTaskDetails> {
  const { data } = await apiClient.get<EmployeeCompletedTaskDetails>(
    `/employee/tasks/completed/${assignmentId}`,
  )
  return data
}

export async function listTasks(filters: AdminTaskFilters = {}): Promise<AdminTaskPage> {
  const { data } = await apiClient.get<AdminTaskPage>('/tasks', {
    params: { page: 0, size: 100, sort: 'updatedAtUtc,desc', ...filters },
  })
  return data
}

export async function listCompletedTasks(filters: AdminTaskFilters = {}): Promise<CompletedTaskPage> {
  const { data } = await apiClient.get<CompletedTaskPage>('/tasks/completed', {
    params: { page: 0, size: 100, sort: 'completedAtUtc,desc', ...filters },
  })
  return data
}

export async function listAdminTabAssignments(
  filters: TaskAssignmentFilters,
): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>('/tasks/tabs', {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc', ...filters },
  })
  return data
}

export async function createTask(request: TaskDefinitionRequest): Promise<TaskDefinition> {
  const { data } = await apiClient.post<TaskDefinition>('/tasks', request)
  return data
}

export async function updateTask(taskId: number, request: TaskDefinitionRequest): Promise<TaskDefinition> {
  const { data } = await apiClient.put<TaskDefinition>(`/tasks/${taskId}`, request)
  return data
}

export async function listTaskAssignments(taskId: number): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>(`/tasks/${taskId}/assignments`, {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc' },
  })
  return data
}

export async function completeTaskAssignment(assignmentId: number): Promise<TaskAssignment> {
  const { data } = await apiClient.post<TaskAssignment>(
    `/tasks/assignments/${assignmentId}/complete`,
  )
  return data
}

export async function sendBackTaskAssignment(
  assignmentId: number,
  adminNote: string | null,
): Promise<TaskAssignment> {
  const { data } = await apiClient.post<TaskAssignment>(
    `/tasks/assignments/${assignmentId}/send-back`,
    { adminNote },
  )
  return data
}

export interface TaskComment {
  id: number
  taskAssignmentId: number
  employeeId: number
  employeeName: string
  commentText: string
  createdAtUtc: string
}

export interface TaskCommentPage {
  content: TaskComment[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function listAdminAssignmentComments(
  assignmentId: number,
): Promise<TaskCommentPage> {
  const { data } = await apiClient.get<TaskCommentPage>(
    `/tasks/assignments/${assignmentId}/comments`,
    { params: { page: 0, size: 100, sort: 'createdAtUtc,desc' } },
  )
  return data
}

export async function listMyAssignmentComments(
  assignmentId: number,
): Promise<TaskCommentPage> {
  const { data } = await apiClient.get<TaskCommentPage>(
    `/employee/tasks/assignments/${assignmentId}/comments`,
    { params: { page: 0, size: 100, sort: 'createdAtUtc,desc' } },
  )
  return data
}

export async function assignTask(
  taskId: number,
  request: { employeeId: number; scheduledFor: string },
): Promise<TaskAssignment> {
  const { data } = await apiClient.post<TaskAssignment>(`/tasks/${taskId}/assignments`, request)
  return data
}

export interface TaskTimer {
  id: number
  taskAssignmentId: number
  attendanceSessionId: number
  startedAtUtc: string
  endedAtUtc: string | null
  endReason: 'BREAK' | 'CLOCK_OUT' | 'MANUAL' | null
  endReasonLabel: string | null
  durationSeconds: number
}

export async function listMyTaskAssignments(): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>('/employee/tasks/assignments', {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc' },
  })
  return data
}

/** Tab/period filtered "my assignments"; the server scopes rows to the principal. */
export async function listMyTaskAssignmentsFiltered(
  filters: TaskAssignmentFilters = {},
): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>('/employee/tasks/assignments', {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc', ...filters },
  })
  return data
}

export async function listOverdueTaskAssignments(
  page = 0,
  size = 20,
): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>('/tasks/assignments/overdue', {
    params: { page, size, sort: 'scheduledFor' },
  })
  return data
}

export async function updateMyTaskStatus(
  assignmentId: number,
  status: TaskAssignmentStatus,
): Promise<TaskAssignment> {
  const { data } = await apiClient.patch<TaskAssignment>(
    `/employee/tasks/assignments/${assignmentId}/status`,
    { status },
  )
  return data
}

export async function getActiveTaskTimer(): Promise<TaskTimer | null> {
  const response = await apiClient.get<TaskTimer | null>('/task-timers/active')
  return response.status === 204 ? null : response.data
}

export async function startTaskTimer(taskAssignmentId: number): Promise<TaskTimer> {
  const { data } = await apiClient.post<TaskTimer>('/task-timers', { taskAssignmentId })
  return data
}

export async function stopTaskTimer(timerId: number): Promise<TaskTimer> {
  const { data } = await apiClient.post<TaskTimer>(`/task-timers/${timerId}/stop`)
  return data
}

export interface TaskTimerPage {
  content: TaskTimer[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function listAssignmentTimers(assignmentId: number): Promise<TaskTimerPage> {
  const { data } = await apiClient.get<TaskTimerPage>(
    `/employee/tasks/assignments/${assignmentId}/timers`,
    { params: { page: 0, size: 20, sort: 'startedAtUtc,desc' } },
  )
  return data
}

export type TaskExtensionStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface TaskExtension {
  id: number
  taskAssignmentId: number
  employeeId: number
  employeeName?: string | null
  employeeCode?: string | null
  department?: string | null
  reviewedByName?: string | null
  taskTitleSnapshot?: string | null
  requestedDays: number
  approvedDays: number | null
  reason: string
  status: TaskExtensionStatus
  reviewerReason: string | null
  requestedAtUtc: string
  reviewedAtUtc: string | null
  effectiveDueOn: string | null
}

export interface TaskExtensionPage {
  content: TaskExtension[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function requestTaskExtension(
  assignmentId: number,
  request: { requestedDays: number; reason: string },
): Promise<TaskExtension> {
  const { data } = await apiClient.post<TaskExtension>(
    `/employee/tasks/assignments/${assignmentId}/extension-requests`,
    request,
  )
  return data
}

export async function listMyExtensionRequests(): Promise<TaskExtensionPage> {
  const { data } = await apiClient.get<TaskExtensionPage>('/employee/tasks/extension-requests', {
    params: { page: 0, size: 50 },
  })
  return data
}

export async function listAdminExtensionRequests(
  page = 0,
  size = 100,
  period?: AttendanceReportPeriod,
  date?: string,
): Promise<TaskExtensionPage> {
  const { data } = await apiClient.get<TaskExtensionPage>('/tasks/extension-requests', {
    params: { page, size, ...(period ? { period } : {}), ...(date ? { date } : {}) },
  })
  return data
}

export async function decideExtensionRequest(
  requestId: number,
  request: { decision: 'APPROVED' | 'REJECTED'; approvedDays?: number | null; reason: string },
): Promise<TaskExtension> {
  const { data } = await apiClient.post<TaskExtension>(
    `/tasks/extension-requests/${requestId}/decision`,
    request,
  )
  return data
}
