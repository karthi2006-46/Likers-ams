import { apiClient } from './client'

export type AttendanceReportPeriod = 'DAILY' | 'WEEKLY' | 'MONTHLY'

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
