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
