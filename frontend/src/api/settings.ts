import { apiClient } from './client'

export interface BusinessSetting {
  key: string
  description: string
  activation: string
  value: string | null
  updatedBy: number | null
  updatedAtUtc: string | null
}

export interface BusinessSettingHistory {
  id: number
  versionLabel: string
  value: string
  effectiveFrom: string
  createdBy: number
  createdAtUtc: string
}

export async function listBusinessSettings(): Promise<BusinessSetting[]> {
  const { data } = await apiClient.get<BusinessSetting[]>('/admin/business-settings')
  return data
}

export async function updateBusinessSetting(
  key: string,
  request: { value: unknown; reason?: string | null },
): Promise<BusinessSetting> {
  const { data } = await apiClient.put<BusinessSetting>(
    `/admin/business-settings/${key}`,
    request,
  )
  return data
}

export async function getBusinessSettingHistory(
  key: string,
): Promise<BusinessSettingHistory[]> {
  const { data } = await apiClient.get<BusinessSettingHistory[]>(
    `/admin/business-settings/${key}/history`,
  )
  return data
}
