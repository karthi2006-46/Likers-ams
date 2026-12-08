import { apiClient } from './client'

export interface AuditLogEntry {
  id: number
  actorId: number | null
  action: string
  entityType: string
  entityId: string
  occurredAtUtc: string
  beforeValues: Record<string, unknown> | null
  afterValues: Record<string, unknown> | null
  reason: string | null
}

export interface AuditLogPage {
  content: AuditLogEntry[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface AuditFilters {
  from?: string
  to?: string
  actorId?: string
  action?: string
  entityType?: string
}

export async function searchAuditLog(
  filters: AuditFilters,
  page = 0,
): Promise<AuditLogPage> {
  const { data } = await apiClient.get<AuditLogPage>('/admin/audit', {
    params: {
      ...filters,
      actorId: filters.actorId ? Number(filters.actorId) : undefined,
      page,
      size: 50,
    },
  })
  return data
}
