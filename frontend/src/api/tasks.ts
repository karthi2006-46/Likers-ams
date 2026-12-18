import { apiClient } from './client'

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
}

export interface TaskAssignmentPage {
  content: TaskAssignment[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function listTasks(archived = false): Promise<TaskDefinitionPage> {
  const { data } = await apiClient.get<TaskDefinitionPage>('/tasks', {
    params: { archived, page: 0, size: 100, sort: 'updatedAtUtc,desc' },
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

export async function archiveTask(taskId: number): Promise<TaskDefinition> {
  const { data } = await apiClient.patch<TaskDefinition>(`/tasks/${taskId}/archive`)
  return data
}

export async function listTaskAssignments(taskId: number): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>(`/tasks/${taskId}/assignments`, {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc' },
  })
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

export async function listAdminExtensionRequests(page = 0, size = 100): Promise<TaskExtensionPage> {
  const { data } = await apiClient.get<TaskExtensionPage>('/tasks/extension-requests', {
    params: { page, size },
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
