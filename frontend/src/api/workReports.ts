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
  summary: string
  tomorrowPlan?: string
  items?: WorkReportSendItem[]
}

export async function getTrackedTasks(reportDate?: string): Promise<TrackedTasksResponse> {
  const { data } = await apiClient.get<TrackedTasksResponse>(
    '/employee/work-reports/tracked-tasks',
    { params: reportDate ? { reportDate } : {} },
  )
  return data
}

export async function sendEmployeeWorkReport(request: WorkReportSendRequest): Promise<void> {
  await apiClient.post('/employee/work-reports/send', request)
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
