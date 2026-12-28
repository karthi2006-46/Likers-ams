import { apiClient } from './client'

export type AttendanceState = 'NOT_STARTED' | 'WORKING' | 'ON_BREAK' | 'COMPLETED'
export type AttendanceDayType = 'WORKING_DAY' | 'LEAVE' | 'HOLIDAY' | 'WEEKLY_OFF'
export type AttendanceTone = 'RED' | 'GREEN' | 'YELLOW' | 'NEUTRAL'
export type AttendanceScheduleType = 'FIXED' | 'FLEXIBLE_DAILY' | 'FLEXIBLE_WEEKLY'
export type AttendanceDayResultStatus =
  | 'PRESENT'
  | 'LATE'
  | 'HALF_DAY'
  | 'ABSENT'
  | 'ON_LEAVE'
  | 'HOLIDAY'
  | 'WEEKLY_OFF'
  | 'NEEDS_REVIEW'

export interface AttendanceMetrics {
  loginSeconds: number
  breakSeconds: number
  netWorkSeconds: number
  requiredNetSeconds: number
  breakAllowanceSeconds: number
  shortfallSeconds: number
  overtimeSeconds: number
  late: boolean
  lateMinutes: number
  netWorkTone: AttendanceTone
  breakTone: AttendanceTone
  lateTone: AttendanceTone
  shortfallTone: AttendanceTone
  overtimeTone: AttendanceTone
  lateLabel: string
  netWorkLabel: string
  breakLabel: string
  shortfallLabel: string
  overtimeLabel: string
  scheduleMissing?: boolean
}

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
  dayType?: AttendanceDayType
  metrics?: AttendanceMetrics
  scheduleType?: AttendanceScheduleType | null
  shiftStartTime?: string | null
  shiftEndTime?: string | null
  shiftSeconds?: number
  incomplete?: boolean
  needsReview?: boolean
  dayResultStatus?: AttendanceDayResultStatus | null
}

export interface AttendanceHistoryPage {
  content: AttendanceRecord[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AttendanceHistoryParams {
  from?: string
  to?: string
  page?: number
  size?: number
}

export type CorrectionRequestType =
  | 'MISSING_CLOCK_IN'
  | 'MISSING_CLOCK_OUT'
  | 'INCORRECT_CLOCK_IN'
  | 'INCORRECT_CLOCK_OUT'
  | 'INCORRECT_BREAK_START'
  | 'INCORRECT_BREAK_END'
  | 'INCORRECT_ATTENDANCE_DATE'

export type CorrectionRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

export interface CorrectionRequest {
  id: number
  employeeId: number
  employeeName?: string | null
  employeeCode?: string | null
  department?: string | null
  attendanceSessionId: number
  workday: string
  type: CorrectionRequestType
  status: CorrectionRequestStatus
  reason: string
  originalWorkday?: string | null
  originalClockInAtUtc?: string | null
  originalClockOutAtUtc?: string | null
  originalBreakStartedAtUtc?: string | null
  originalBreakEndedAtUtc?: string | null
  requestedClockInAtUtc: string | null
  requestedClockOutAtUtc: string | null
  requestedWorkday: string | null
  breakId: number | null
  requestedBreakStartedAtUtc: string | null
  requestedBreakEndedAtUtc: string | null
  requestedAtUtc: string
  reviewedBy: number | null
  reviewedByName?: string | null
  reviewedAtUtc: string | null
  reviewerReason: string | null
}

export interface CorrectionRequestPage {
  content: CorrectionRequest[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface CorrectionRequestInput {
  type: CorrectionRequestType
  reason: string
  requestedClockInAtUtc?: string | null
  requestedClockOutAtUtc?: string | null
  requestedWorkday?: string | null
  breakId?: number | null
  requestedBreakStartedAtUtc?: string | null
  requestedBreakEndedAtUtc?: string | null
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

export async function getAttendanceHistory(
  params: AttendanceHistoryParams = {},
): Promise<AttendanceHistoryPage> {
  const { data } = await apiClient.get<AttendanceHistoryPage>('/attendance/history', {
    params: {
      page: params.page ?? 0,
      size: params.size ?? 31,
      sort: 'workday,desc',
      ...(params.from ? { from: params.from } : {}),
      ...(params.to ? { to: params.to } : {}),
    },
  })
  return data
}

export async function listMyCorrections(): Promise<CorrectionRequestPage> {
  const { data } = await apiClient.get<CorrectionRequestPage>('/attendance/corrections', {
    params: { page: 0, size: 50 },
  })
  return data
}

export async function submitCorrection(
  sessionId: number,
  request: CorrectionRequestInput,
): Promise<CorrectionRequest> {
  const { data } = await apiClient.post<CorrectionRequest>(
    `/attendance/${sessionId}/corrections`,
    request,
  )
  return data
}

export async function cancelCorrection(requestId: number): Promise<CorrectionRequest> {
  const { data } = await apiClient.post<CorrectionRequest>(
    `/attendance/corrections/${requestId}/cancel`,
  )
  return data
}

export async function listAdminCorrections(
  page = 0,
  size = 100,
  period?: string,
  date?: string,
): Promise<CorrectionRequestPage> {
  const { data } = await apiClient.get<CorrectionRequestPage>('/admin/attendance/corrections', {
    params: { page, size, ...(period ? { period } : {}), ...(date ? { date } : {}) },
  })
  return data
}

export async function decideAdminCorrection(
  requestId: number,
  decision: 'APPROVED' | 'REJECTED',
  reason: string,
): Promise<CorrectionRequest> {
  const { data } = await apiClient.post<CorrectionRequest>(
    `/admin/attendance/corrections/${requestId}/decision`,
    { decision, reason },
  )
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

export async function getTeamAttendance(page = 0, size = 100): Promise<TeamAttendancePage> {
  const { data } = await apiClient.get<TeamAttendancePage>('/admin/attendance/team-state', {
    params: { page, size, sort: 'employeeCode,asc' },
  })
  return data
}

export async function getAttendanceReviewSummary(): Promise<AttendanceReviewSummary> {
  const { data } = await apiClient.get<AttendanceReviewSummary>('/admin/attendance/review-summary')
  return data
}
