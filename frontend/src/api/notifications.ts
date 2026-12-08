import { apiClient } from './client'

export interface NotificationItem {
  id: number
  category: string
  title: string
  message: string
  createdAtUtc: string
  readAtUtc: string | null
}

export interface NotificationPage {
  content: NotificationItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export async function listNotifications(): Promise<NotificationPage> {
  const { data } = await apiClient.get<NotificationPage>('/notifications', {
    params: { page: 0, size: 50, sort: 'createdAtUtc,desc' },
  })
  return data
}

export async function markNotificationRead(id: number): Promise<NotificationItem> {
  const { data } = await apiClient.patch<NotificationItem>(`/notifications/${id}/read`)
  return data
}
