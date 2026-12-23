import { apiClient } from './client'

export type ScheduleType = 'FIXED' | 'FLEXIBLE_DAILY' | 'FLEXIBLE_WEEKLY'

export interface ScheduleRecord {
  id: number
  name: string
  scheduleType: ScheduleType
  fixedStartTime: string | null
  fixedEndTime: string | null
  requiredMinutes: number | null
  allowedStartTime: string | null
  allowedEndTime: string | null
  gracePeriodMinutes: number | null
  breakAllowanceMinutes?: number | null
  workingDays: number[]
  active: boolean
  createdAtUtc: string
  updatedAtUtc: string
}

export interface SchedulePage {
  content: ScheduleRecord[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface ScheduleDefinition {
  name: string
  scheduleType: ScheduleType
  fixedStartTime: string | null
  fixedEndTime: string | null
  requiredMinutes: number | null
  allowedStartTime: string | null
  allowedEndTime: string | null
  gracePeriodMinutes: number | null
  breakAllowanceMinutes: number | null
  workingDays: number[]
}

export interface ScheduleAssignment {
  id: number
  scheduleId: number
  scheduleName: string
  employeeId: number
  employeeCode: string
  employeeName: string
  effectiveFrom: string
  effectiveTo: string | null
}

export async function listSchedules(page = 0, size = 100): Promise<SchedulePage> {
  const { data } = await apiClient.get<SchedulePage>('/schedules', {
    params: { page, size, sort: 'name,asc' },
  })
  return data
}

export async function createSchedule(request: ScheduleDefinition): Promise<ScheduleRecord> {
  const { data } = await apiClient.post<ScheduleRecord>('/schedules', request)
  return data
}

export async function updateSchedule(
  scheduleId: number,
  request: ScheduleDefinition,
): Promise<ScheduleRecord> {
  const { data } = await apiClient.put<ScheduleRecord>(`/schedules/${scheduleId}`, request)
  return data
}

export async function setScheduleActive(scheduleId: number, active: boolean): Promise<ScheduleRecord> {
  const { data } = await apiClient.patch<ScheduleRecord>(`/schedules/${scheduleId}/active`, { active })
  return data
}

export async function listScheduleAssignments(scheduleId: number): Promise<ScheduleAssignment[]> {
  const { data } = await apiClient.get<ScheduleAssignment[]>(`/schedules/${scheduleId}/assignments`)
  return data
}

export async function assignSchedule(
  scheduleId: number,
  request: { employeeId: number; effectiveFrom: string; effectiveTo: string | null },
): Promise<ScheduleAssignment> {
  const { data } = await apiClient.post<ScheduleAssignment>(
    `/schedules/${scheduleId}/assignments`,
    request,
  )
  return data
}

export async function closeScheduleAssignment(
  assignmentId: number,
  effectiveTo: string,
): Promise<ScheduleAssignment> {
  const { data } = await apiClient.patch<ScheduleAssignment>(
    `/schedules/assignments/${assignmentId}/end-date`,
    { effectiveTo },
  )
  return data
}

export async function deleteSchedule(scheduleId: number): Promise<void> {
  await apiClient.delete(`/schedules/${scheduleId}`)
}

