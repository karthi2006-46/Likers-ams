import { apiClient } from './client'

export type ExplanationDecision = 'PENDING' | 'ACCEPTED' | 'REJECTED'

export interface AttendanceExplanation {
  id: number
  attendanceSessionId: number
  workday: string
  reason: string
  supportingNote: string | null
  decision: ExplanationDecision
  reviewerReason: string | null
  createdAtUtc: string
  reviewedAtUtc: string | null
}

export interface AttendanceReviewItem {
  attendanceSessionId: number
  employeeId: number
  employeeName: string
  employeeCode: string
  workday: string
  clockInAtUtc: string
  clockOutAtUtc: string | null
  reviewReason: string
  explanation: AttendanceExplanation | null
}

export interface AttendanceReviewPage {
  content: AttendanceReviewItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface EmployeeExplanationRequest {
  reason: string
  supportingNote: string | null
}

export interface AttendanceCorrectionRequest {
  clockInAtUtc: string
  clockOutAtUtc: string
  reason: string
}

export async function listAdminAttendanceReviews(params: {
  page?: number
  size?: number
  period?: string
  date?: string
} = {}): Promise<AttendanceReviewPage> {
  const { data } = await apiClient.get<AttendanceReviewPage>('/admin/attendance/reviews', {
    params: {
      page: params.page ?? 0,
      size: params.size ?? 100,
      sort: 'workday,desc',
      ...(params.period ? { period: params.period } : {}),
      ...(params.date ? { date: params.date } : {}),
    },
  })
  return data
}

export async function listMyAttendanceReviews(): Promise<AttendanceReviewPage> {
  const { data } = await apiClient.get<AttendanceReviewPage>('/attendance/reviews', {
    params: { page: 0, size: 100, sort: 'workday,desc' },
  })
  return data
}

export async function flagAttendanceForReview(
  sessionId: number,
  reason: string,
): Promise<AttendanceReviewItem> {
  const { data } = await apiClient.post<AttendanceReviewItem>(
    `/admin/attendance/sessions/${sessionId}/review`,
    { reason },
  )
  return data
}

export async function submitAttendanceExplanation(
  sessionId: number,
  request: EmployeeExplanationRequest,
): Promise<AttendanceExplanation> {
  const { data } = await apiClient.post<AttendanceExplanation>(
    `/attendance/${sessionId}/explanation`,
    request,
  )
  return data
}

export async function decideAttendanceExplanation(
  explanationId: number,
  decision: Exclude<ExplanationDecision, 'PENDING'>,
  reason: string,
): Promise<AttendanceExplanation> {
  const { data } = await apiClient.post<AttendanceExplanation>(
    `/admin/attendance/explanations/${explanationId}/decision`,
    { decision, reason },
  )
  return data
}

export async function correctAttendance(
  sessionId: number,
  request: AttendanceCorrectionRequest,
): Promise<unknown> {
  const { data } = await apiClient.put(
    `/admin/attendance/sessions/${sessionId}/correction`,
    request,
  )
  return data
}
