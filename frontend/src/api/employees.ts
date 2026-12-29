import { apiClient } from './client'

export interface EmployeeRecord {
  id: number
  loginId: string
  employeeCode: string
  email: string
  firstName: string
  lastName: string
  department: string | null
  designation: string | null
  active: boolean
  createdAtUtc: string
  updatedAtUtc: string
}

export interface EmployeePage {
  content: EmployeeRecord[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface EmployeeProfileRequest {
  loginId: string
  employeeCode: string
  email: string
  firstName: string
  lastName: string
  department: string | null
  designation: string | null
}

export interface EmployeeCreateRequest extends EmployeeProfileRequest {
  initialPassword: string
}

export interface EmployeeListOptions {
  page?: number
  size?: number
  search?: string
  active?: boolean
}

export async function listEmployees(options: EmployeeListOptions = {}): Promise<EmployeePage> {
  const { data } = await apiClient.get<EmployeePage>('/employees', {
    params: {
      page: options.page ?? 0,
      size: options.size ?? 20,
      sort: 'employeeCode,asc',
      ...(options.search ? { search: options.search } : {}),
      ...(options.active === undefined ? {} : { active: options.active }),
    },
  })
  return data
}

export async function createEmployee(request: EmployeeCreateRequest): Promise<EmployeeRecord> {
  const { data } = await apiClient.post<EmployeeRecord>('/employees', request)
  return data
}

export interface WelcomeEmailStatus {
  status: string
  message: string | null
}

export async function getWelcomeEmailStatus(employeeId: number): Promise<WelcomeEmailStatus> {
  const { data } = await apiClient.get<WelcomeEmailStatus>(`/employees/${employeeId}/welcome-email-status`)
  return data
}

export async function updateEmployee(
  employeeId: number,
  request: EmployeeProfileRequest,
): Promise<EmployeeRecord> {
  const { data } = await apiClient.put<EmployeeRecord>(`/employees/${employeeId}`, request)
  return data
}

export async function setEmployeeActive(
  employeeId: number,
  active: boolean,
): Promise<EmployeeRecord> {
  const { data } = await apiClient.patch<EmployeeRecord>(`/employees/${employeeId}/active`, { active })
  return data
}
