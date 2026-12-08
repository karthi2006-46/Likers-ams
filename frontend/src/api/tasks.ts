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
  durationSeconds: number
}

export async function listMyTaskAssignments(): Promise<TaskAssignmentPage> {
  const { data } = await apiClient.get<TaskAssignmentPage>('/employee/tasks/assignments', {
    params: { page: 0, size: 100, sort: 'scheduledFor,desc' },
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
