import { apiClient } from './client'

export interface AuthenticatedUser {
  loginId: string
  role: 'ADMIN' | 'EMPLOYEE'
  mustChangePassword: boolean
}

interface CsrfTokenResponse {
  token: string
}

export interface LoginCredentials {
  loginId: string
  password: string
}

export interface PasswordChangeRequest {
  currentPassword: string
  newPassword: string
}

let csrfToken: string | undefined

export async function getCsrfToken(): Promise<void> {
  const { data } = await apiClient.get<CsrfTokenResponse>('/auth/csrf')
  csrfToken = data.token
  apiClient.defaults.headers.common['X-CSRF-TOKEN'] = csrfToken
}

export async function login(credentials: LoginCredentials): Promise<AuthenticatedUser> {
  await getCsrfToken()
  const { data } = await apiClient.post<AuthenticatedUser>('/auth/login', credentials)
  await getCsrfToken()
  return data
}

export async function currentUser(): Promise<AuthenticatedUser> {
  const { data } = await apiClient.get<AuthenticatedUser>('/auth/me')
  return data
}

export async function changePassword(request: PasswordChangeRequest): Promise<void> {
  await apiClient.post('/auth/password/change', request)
}

export async function logout(): Promise<void> {
  if (!csrfToken) {
    await getCsrfToken()
  }
  await apiClient.post('/auth/logout')
  csrfToken = undefined
  delete apiClient.defaults.headers.common['X-CSRF-TOKEN']
}
