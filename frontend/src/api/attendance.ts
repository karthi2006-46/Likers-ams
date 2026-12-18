import { apiClient } from './client'

export type AttendanceState = 'NOT_STARTED' | 'WORKING' | 'ON_BREAK' | 'COMPLETED'

export interface AttendanceBreak {
  id: number
  startedAtUtc: string
  endedAtUtc: string | null
  durationSeconds: number
}

export interface AttendanceRecord {
  id: number | null
  employeeId: number
  workday: string
  clockInAtUtc: string | null
  clockOutAtUtc: string | null
  timezoneId: string
  state: AttendanceState
  workedSeconds: number
  breakSeconds: number
  breaks: AttendanceBreak[]
}

export interface AttendanceHistoryPage {
  content: AttendanceRecord[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface TeamAttendanceItem {
  employeeId: number
  employeeCode: string
  employeeName: string
  department: string | null
  designation: string | null
  attendance: AttendanceRecord
}

export interface TeamAttendancePage {
  content: TeamAttendanceItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AttendanceReviewSummary {
  needsReviewCount: number
}

export async function getTodayAttendance(): Promise<AttendanceRecord> {
  const { data } = await apiClient.get<AttendanceRecord>('/attendance/today')
  return data
}

export async function getAttendanceHistory(): Promise<AttendanceHistoryPage> {
  const { data } = await apiClient.get<AttendanceHistoryPage>('/attendance/history', {
    params: { page: 0, size: 31, sort: 'workday,desc' },
  })
  return data
}

export async function clockIn(): Promise<AttendanceRecord> {
  const { data } = await apiClient.post<AttendanceRecord>('/attendance/clock-in')
  return data
}

export async function clockOut(): Promise<AttendanceRecord> {
  const { data } = await apiClient.post<AttendanceRecord>('/attendance/clock-out')
  return data
}

export async function startBreak(): Promise<AttendanceRecord> {
  const { data } = await apiClient.post<AttendanceRecord>('/attendance/breaks/start')
  return data
}

export async function endBreak(breakId: number): Promise<AttendanceRecord> {
  const { data } = await apiClient.post<AttendanceRecord>(`/attendance/breaks/${breakId}/end`)
  return data
}

export async function getTeamAttendance(): Promise<TeamAttendancePage> {
  const { data } = await apiClient.get<TeamAttendancePage>('/admin/attendance/team-state', {
    params: { page: 0, size: 100, sort: 'employeeCode,asc' },
  })
  return data
}

export async function getAttendanceReviewSummary(): Promise<AttendanceReviewSummary> {
  const { data } = await apiClient.get<AttendanceReviewSummary>('/admin/attendance/review-summary')
  return data
}
