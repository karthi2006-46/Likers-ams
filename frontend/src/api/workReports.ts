import { apiClient } from './client'

export type WorkReportStatus = 'DRAFT' | 'SUBMITTED'

export interface WorkReportItem {
  id: number | null
  taskDescription: string
  projectName: string | null
  minutesSpent: number
}

export interface WorkReport {
  id: number | null
  employeeId: number
  employeeName: string | null
  reportDate: string
  summary: string | null
  blockers: string | null
  status: WorkReportStatus
  submittedAtUtc: string | null
  updatedAtUtc: string | null
  items: WorkReportItem[]
  editable: boolean
}

export interface WorkReportInput {
  summary: string
  blockers: string
  items: Array<{ taskDescription: string; projectName: string | null; minutesSpent: number }>
}

export interface WorkReportPage {
  content: WorkReport[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function getTodayWorkReport(): Promise<WorkReport> {
  const { data } = await apiClient.get<WorkReport>('/work-reports/today')
  return data
}

export async function saveTodayWorkReport(input: WorkReportInput): Promise<WorkReport> {
  const { data } = await apiClient.put<WorkReport>('/work-reports/today', input)
  return data
}

export async function submitTodayWorkReport(): Promise<WorkReport> {
  const { data } = await apiClient.post<WorkReport>('/work-reports/today/submit')
  return data
}

export async function listMyWorkReports(params: {
  from?: string
  to?: string
} = {}): Promise<WorkReportPage> {
  const { data } = await apiClient.get<WorkReportPage>('/work-reports', {
    params: { page: 0, size: 20, ...params },
  })
  return data
}

export async function listAdminWorkReports(params: {
  date?: string
  employeeId?: number
} = {}): Promise<WorkReportPage> {
  const { data } = await apiClient.get<WorkReportPage>('/admin/work-reports', {
    params: { page: 0, size: 100, ...params },
  })
  return data
}

export async function adminEditWorkReport(
  reportId: number,
  report: WorkReportInput,
  reason: string,
): Promise<WorkReport> {
  const { data } = await apiClient.put<WorkReport>(`/admin/work-reports/${reportId}`, {
    report,
    reason,
  })
  return data
}

const DRAFT_PREFIX = 'ams:work-report-draft:'

export interface TrackedTask {
  title: string
  project: string | null
  priority: string | null
  systemStatus: string | null
  assignmentId: number | null
  minutes: number
}

export interface TrackedTasksResponse {
  today: string
  reportDate: string
  tasks: TrackedTask[]
}

export type WorkReportItemStatus = 'COMPLETED' | 'IN_PROGRESS' | 'NOT_STARTED' | 'BLOCKED'

export interface WorkReportSendItem {
  title: string
  project?: string | null
  priority?: string | null
  minutes: number
  note?: string | null
  status: WorkReportItemStatus
}

export interface WorkReportSendRequest {
  reportDate?: string
  clientToken: string
  summary: string
  tomorrowPlan?: string
  items?: WorkReportSendItem[]
}

export interface WorkReportSendResponse {
  status: string
  warning: string | null
}

export type WorkReportPeriod = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY'

export interface WorkReportHistoryEntry {
  id: number
  reportDate: string
  itemCount: number
  completedCount: number
  sentAtUtc: string
}

export interface WorkReportHistoryPage {
  content: WorkReportHistoryEntry[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface WorkReportHistoryItem {
  title: string
  project: string | null
  priority: string | null
  minutes: number
  note: string | null
  status: WorkReportItemStatus | string
  systemStatus: string | null
}

export interface WorkReportHistoryAttendance {
  recorded: boolean
  scheduleLabel: string | null
  firstSignIn: string | null
  lastSignOut: string | null
  sessions: string[]
  loginTime: string | null
  breakTime: string | null
  netWorkTime: string | null
  lateBy: string | null
  overtime: string | null
}

export interface WorkReportHistoryDetail {
  id: number
  reportDate: string
  sentAtUtc: string
  summary: string
  items: WorkReportHistoryItem[]
  tomorrowPlan: string | null
  attendance: WorkReportHistoryAttendance
}

export async function getTrackedTasks(reportDate?: string): Promise<TrackedTasksResponse> {
  const { data } = await apiClient.get<TrackedTasksResponse>(
    '/employee/work-reports/tracked-tasks',
    { params: reportDate ? { reportDate } : {} },
  )
  return data
}

export async function sendEmployeeWorkReport(
  request: WorkReportSendRequest,
): Promise<WorkReportSendResponse> {
  const { data } = await apiClient.post<WorkReportSendResponse>(
    '/employee/work-reports/send',
    request,
  )
  return data
}

export async function getWorkReportHistory(
  period: WorkReportPeriod,
  date?: string,
  page = 0,
): Promise<WorkReportHistoryPage> {
  const { data } = await apiClient.get<WorkReportHistoryPage>('/employee/work-reports/history', {
    params: { period, ...(date ? { date } : {}), page, size: 20 },
  })
  return data
}

export async function getWorkReportHistoryDetail(
  reportId: number,
): Promise<WorkReportHistoryDetail> {
  const { data } = await apiClient.get<WorkReportHistoryDetail>(
    `/employee/work-reports/history/${reportId}`,
  )
  return data
}

export function workReportDraftKey(loginId: string): string {
  return `${DRAFT_PREFIX}${loginId}`
}

export function clearWorkReportDrafts(): void {
  try {
    Object.keys(sessionStorage)
      .filter((key) => key.startsWith(DRAFT_PREFIX))
      .forEach((key) => sessionStorage.removeItem(key))
  } catch {
    // sessionStorage may be unavailable; the draft is then memory-only.
  }
}
