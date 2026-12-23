import { apiClient } from './client'

export interface HolidayEmployee {
  id: number
  employeeCode: string
  name: string
}

export interface HolidayRecord {
  id: number
  holidayDate: string
  name: string
  holidayType: string
  appliesGlobally: boolean
  active: boolean
  employees: HolidayEmployee[]
  createdAtUtc: string
  updatedAtUtc: string
}

export interface HolidayPage {
  content: HolidayRecord[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface HolidayDefinition {
  holidayDate: string
  name: string
  holidayType: string
  appliesGlobally: boolean
  employeeIds: number[]
}

export async function listHolidays(page = 0, size = 100): Promise<HolidayPage> {
  const { data } = await apiClient.get<HolidayPage>('/holidays', {
    params: { page, size, sort: 'holidayDate,asc' },
  })
  return data
}

export async function createHoliday(request: HolidayDefinition): Promise<HolidayRecord> {
  const { data } = await apiClient.post<HolidayRecord>('/holidays', request)
  return data
}

export async function updateHoliday(
  holidayId: number,
  request: HolidayDefinition,
): Promise<HolidayRecord> {
  const { data } = await apiClient.put<HolidayRecord>(`/holidays/${holidayId}`, request)
  return data
}

export async function setHolidayActive(holidayId: number, active: boolean): Promise<HolidayRecord> {
  const { data } = await apiClient.patch<HolidayRecord>(`/holidays/${holidayId}/active`, { active })
  return data
}

export async function deleteHoliday(holidayId: number): Promise<void> {
  await apiClient.delete(`/holidays/${holidayId}`)
}

