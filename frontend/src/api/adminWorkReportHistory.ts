import { apiClient } from './client'
import type { WorkReportPeriod } from './workReports'

export interface AdminWorkReportHistoryEntry {
  id: number
  employeeName: string | null
  employeeCode: string | null
  department: string | null
  reportDate: string
  itemCount: number
  completedCount: number
  inProgressCount: number
  notStartedCount: number
  blockedCount: number
  tomorrowPlanPresent: boolean
  sentAtCompanyTime: string
}

export interface AdminWorkReportHistorySummary {
  totalReports: number
  distinctEmployees: number
  completed: number
  inProgress: number
  notStarted: number
  blocked: number
}

export interface AdminWorkReportHistoryPage {
  content: AdminWorkReportHistoryEntry[]
  summary: AdminWorkReportHistorySummary
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AdminWorkReportHistoryEmployeeBlock {
  employeeId: number
  employeeCode: string
  firstName: string
  lastName: string
  department: string | null
  designation: string | null
}

export interface AdminWorkReportHistoryDetail {
  id: number
  employee: AdminWorkReportHistoryEmployeeBlock | null
  reportDate: string
  sentAtCompanyTime: string
  summary: string
  itemCount: number
  completedCount: number
  inProgressCount: number
  notStartedCount: number
  blockedCount: number
  items: Array<{
    title: string | null
    project: string | null
    priority: string | null
    minutes: number
    note: string | null
    status: string | null
    systemStatus: string | null
  }>
  tomorrowPlanPresent: boolean
  tomorrowPlan: string | null
  attendance: {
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
}

export interface MissingWorkReportEmployee {
  employeeId: number
  employeeCode: string
  employeeName: string
  department: string | null
}

export interface MissingWorkReportResponse {
  date: string
  content: MissingWorkReportEmployee[]
}

export async function listAdminWorkReportHistory(params: {
  period: WorkReportPeriod
  date?: string
  employeeId?: number
  page?: number
  size?: number
}): Promise<AdminWorkReportHistoryPage> {
  const { data } = await apiClient.get<AdminWorkReportHistoryPage>('/admin/work-report-history', {
    params: {
      period: params.period,
      ...(params.date ? { date: params.date } : {}),
      ...(params.employeeId ? { employeeId: params.employeeId } : {}),
      page: params.page ?? 0,
      size: params.size ?? 20,
    },
  })
  return data
}

export async function getAdminWorkReportHistoryDetail(
  reportId: number,
): Promise<AdminWorkReportHistoryDetail> {
  const { data } = await apiClient.get<AdminWorkReportHistoryDetail>(
    `/admin/work-report-history/${reportId}`,
  )
  return data
}

export async function listMissingAdminWorkReportHistory(date?: string): Promise<MissingWorkReportResponse> {
  const { data } = await apiClient.get<MissingWorkReportResponse>('/admin/work-report-history/missing', {
    params: date ? { date } : {},
  })
  return data
}
