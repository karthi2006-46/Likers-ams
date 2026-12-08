import { apiClient } from './client'

export type LeavePayTreatment = 'PAID' | 'UNPAID'
export type ScheduledLeaveStatus = 'SCHEDULED' | 'CANCELLED'

export interface LeaveType {
  id: number
  name: string
  payTreatment: LeavePayTreatment
  active: boolean
}

export interface ScheduledLeave {
  id: number
  employeeId: number
  employeeName: string
  leaveTypeId: number
  leaveTypeName: string
  payTreatment: LeavePayTreatment
  startsOn: string
  endsOn: string
  reason: string
  status: ScheduledLeaveStatus
  cancellationReason: string | null
  createdAtUtc: string
  updatedAtUtc: string
}

export interface LeavePage {
  content: ScheduledLeave[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface LeaveTypeRequest {
  name: string
  payTreatment: LeavePayTreatment
}

export interface ScheduledLeaveRequest {
  employeeId: number
  leaveTypeId: number
  startsOn: string
  endsOn: string
  reason: string
}

export interface ScheduledLeaveUpdateRequest {
  leaveTypeId: number
  startsOn: string
  endsOn: string
  reason: string
}

export async function listLeaveTypes(): Promise<LeaveType[]> {
  const { data } = await apiClient.get<LeaveType[]>('/admin/leave-types')
  return data
}

export async function createLeaveType(request: LeaveTypeRequest): Promise<LeaveType> {
  const { data } = await apiClient.post<LeaveType>('/admin/leave-types', request)
  return data
}

export async function updateLeaveType(
  id: number,
  request: LeaveTypeRequest,
): Promise<LeaveType> {
  const { data } = await apiClient.put<LeaveType>(`/admin/leave-types/${id}`, request)
  return data
}

export async function setLeaveTypeActive(id: number, active: boolean): Promise<LeaveType> {
  const { data } = await apiClient.patch<LeaveType>(`/admin/leave-types/${id}/active`, { active })
  return data
}

export async function listTeamLeave(): Promise<LeavePage> {
  const { data } = await apiClient.get<LeavePage>('/admin/leaves', {
    params: { page: 0, size: 100, sort: 'startsOn,asc' },
  })
  return data
}

export async function listMyLeave(): Promise<LeavePage> {
  const { data } = await apiClient.get<LeavePage>('/leaves', {
    params: { page: 0, size: 100, sort: 'startsOn,asc' },
  })
  return data
}

export async function scheduleLeave(request: ScheduledLeaveRequest): Promise<ScheduledLeave> {
  const { data } = await apiClient.post<ScheduledLeave>('/admin/leaves', request)
  return data
}

export async function updateScheduledLeave(
  id: number,
  request: ScheduledLeaveUpdateRequest,
): Promise<ScheduledLeave> {
  const { data } = await apiClient.put<ScheduledLeave>(`/admin/leaves/${id}`, request)
  return data
}

export async function cancelScheduledLeave(id: number, reason: string): Promise<ScheduledLeave> {
  const { data } = await apiClient.post<ScheduledLeave>(`/admin/leaves/${id}/cancel`, { reason })
  return data
}
