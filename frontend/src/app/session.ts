import { createContext, useContext } from 'react'
import type { AuthenticatedUser } from '../api/auth'

export interface SessionValue {
  user: AuthenticatedUser
  signOut: () => void
  signingOut: boolean
}

export const SessionContext = createContext<SessionValue | null>(null)

export function useSession(): SessionValue {
  const value = useContext(SessionContext)
  if (!value) {
    throw new Error('useSession must be used inside an authenticated application layout.')
  }
  return value
}
