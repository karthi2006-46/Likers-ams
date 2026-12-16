import axios from 'axios'
import { noteServerTime } from '../lib/serverTime'

export const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  headers: {
    Accept: 'application/json',
    'Content-Type': 'application/json',
  },
  withCredentials: true,
  timeout: 10_000,
})

// Keep the live timers on server time without adding an API field.
apiClient.interceptors.response.use((response) => {
  noteServerTime(response.headers?.date as string | undefined)
  return response
})
