type ErrorResponse = {
  status?: number
  data?: {
    code?: string
    message?: string
  }
}

function responseOf(error: unknown): ErrorResponse | null {
  if (typeof error !== 'object' || error === null || !('response' in error)) return null
  const response = (error as { response?: unknown }).response
  if (typeof response !== 'object' || response === null) return null
  return response as ErrorResponse
}

export function responseMessage(error: unknown, fallback: string): string {
  const response = responseOf(error)
  if (response?.data?.message) return response.data.message
  return fallback
}

export function isUnauthorized(error: unknown): boolean {
  return responseOf(error)?.status === 401
}

export function isSessionExpired(error: unknown): boolean {
  const response = responseOf(error)
  if (response?.status !== 401) return false
  return response.data?.code === 'UNAUTHENTICATED' || response.data?.code === 'SESSION_EXPIRED'
}

export function isConflict(error: unknown): boolean {
  return responseOf(error)?.status === 409
}

export function isNotFound(error: unknown): boolean {
  return responseOf(error)?.status === 404
}
