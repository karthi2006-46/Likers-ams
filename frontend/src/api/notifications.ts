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

export async function listNotifications(params: {
  period?: string
  date?: string
  read?: boolean
  page?: number
  size?: number
} = {}): Promise<NotificationPage> {
  const { data } = await apiClient.get<NotificationPage>('/notifications', {
    params: {
      page: params.page ?? 0,
      size: params.size ?? 50,
      sort: 'createdAtUtc,desc',
      ...(params.period ? { period: params.period } : {}),
      ...(params.date ? { date: params.date } : {}),
      ...(params.read === undefined ? {} : { read: params.read }),
    },
  })
  return data
}

export async function markNotificationRead(id: number): Promise<NotificationItem> {
  const { data } = await apiClient.patch<NotificationItem>(`/notifications/${id}/read`)
  return data
}

export async function getUnreadNotificationCount(): Promise<number> {
  const { data } = await apiClient.get<{ unreadCount: number }>('/notifications/unread-count')
  return data.unreadCount
}

export async function markAllNotificationsRead(): Promise<number> {
  const { data } = await apiClient.patch<{ markedRead: number }>('/notifications/read-all')
  return data.markedRead
}

export type NotificationChannel = 'IN_APP' | 'EMAIL'

export interface NotificationPreference {
  category: string
  channel: NotificationChannel
  enabled: boolean
  critical: boolean
}

export async function listNotificationPreferences(): Promise<NotificationPreference[]> {
  const { data } = await apiClient.get<NotificationPreference[]>('/notifications/preferences')
  return data
}

export async function updateNotificationPreference(request: {
  category: string
  channel: NotificationChannel
  enabled: boolean
}): Promise<NotificationPreference> {
  const { data } = await apiClient.put<NotificationPreference>(
    '/notifications/preferences',
    request,
  )
  return data
}
