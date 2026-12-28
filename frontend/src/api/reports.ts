import { apiClient } from './client'

export type AttendanceReportPeriod = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'YEARLY'

export interface EmployeeAttendanceSummary {
  employeeId: number
  employeeCode: string
  employeeName: string
  sessionCount: number
  completedSessionCount: number
  workedSeconds: number
  breakSeconds: number
}

export interface AttendanceReport {
  period: AttendanceReportPeriod
  from: string
  to: string
  generatedAtUtc: string
  totalSessions: number
  completedSessions: number
  totalWorkedSeconds: number
  totalBreakSeconds: number
  employees: EmployeeAttendanceSummary[]
}

export async function getAttendanceReport(
  period: AttendanceReportPeriod,
  date: string,
  role: 'ADMIN' | 'EMPLOYEE' = 'ADMIN',
): Promise<AttendanceReport> {
  const path = role === 'ADMIN' ? '/admin/reports/attendance' : '/reports/attendance'
  const { data } = await apiClient.get<AttendanceReport>(path, {
    params: { period, date },
  })
  return data
}

export type ReportFormat = 'XLSX' | 'PDF'

export interface PayrollReportParams {
  employeeIds?: number[]
  period?: AttendanceReportPeriod
  date?: string
  from?: string
  to?: string
  format?: ReportFormat
}

export interface DownloadedReport {
  blob: Blob
  filename: string | null
}

function filenameFrom(disposition: string | undefined): string | null {
  if (!disposition) return null
  const match = /filename="?([^";]+)"?/.exec(disposition)
  return match ? match[1] : null
}

async function requestReportBlob(
  path: string,
  params: Record<string, unknown>,
): Promise<DownloadedReport> {
  try {
    const response = await apiClient.get(path, { params, responseType: 'blob' })
    return {
      blob: response.data as Blob,
      filename: filenameFrom(response.headers?.['content-disposition'] as string | undefined),
    }
  } catch (error) {
    const response = (error as { response?: { status?: number; data?: unknown } }).response
    if (response?.data instanceof Blob) {
      const text = await response.data.text()
      let parsed: unknown = { message: text }
      try {
        parsed = JSON.parse(text)
      } catch {
        // Keep the raw text as the message.
      }
      throw { response: { status: response.status, data: parsed } }
    }
    throw error
  }
}

export function downloadPayrollReport(params: PayrollReportParams): Promise<DownloadedReport> {
  return requestReportBlob('/admin/reports/payroll', {
    ...params,
    employeeIds: params.employeeIds?.length ? params.employeeIds : undefined,
  })
}

export function downloadPerformanceReport(
  employeeId: number,
  from: string,
  to: string,
): Promise<DownloadedReport> {
  return requestReportBlob('/admin/reports/performance', { employeeId, from, to })
}
