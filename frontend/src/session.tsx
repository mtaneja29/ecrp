import { createContext, type ReactNode, useContext, useEffect, useState } from 'react'
import { api, ApiError, setOnSessionEnded } from './api'
import type { User } from './types'

interface Session {
  user: User | null
  /** Why the last login ended: it ran out, or the user logged out. null if there was none. */
  endedBy: 'timeout' | 'logout' | null
  logIn: (username: string, password: string) => Promise<void>
  logOut: () => Promise<void>
}

const SessionContext = createContext<Session | null>(null)

/** Who is logged in. Any component can ask with useSession(). */
export function useSession(): Session {
  const session = useContext(SessionContext)
  if (session === null) {
    throw new Error('useSession only works inside SessionProvider')
  }
  return session
}

export function SessionProvider({ children }: { children: ReactNode }) {
  // undefined = we haven't asked the backend yet
  const [user, setUser] = useState<User | null | undefined>(undefined)
  const [endedBy, setEndedBy] = useState<Session['endedBy']>(null)
  const [problem, setProblem] = useState<string | null>(null)

  // after a page reload the login cookie is still there, but only the backend knows whose it is
  useEffect(() => {
    api.me().then(setUser, (error: ApiError) => {
      if (error.status === 401) {
        setUser(null)
      } else {
        setProblem(error.message)
      }
    })
    setOnSessionEnded(() => {
      setUser(null)
      setEndedBy('timeout')
    })
  }, [])

  async function logIn(username: string, password: string) {
    await api.login(username, password)
    setUser(await api.me())
    setEndedBy(null)
  }

  async function logOut() {
    await api.logout()
    // the logout threw away the CSRF token; this 401 brings a new one for the next login
    await api.me().catch(() => {})
    setUser(null)
    setEndedBy('logout')
  }

  if (problem !== null) {
    return (
      <div className="startup-problem" role="alert">
        <p>{problem}</p>
        <button type="button" className="btn" onClick={() => location.reload()}>Try again</button>
      </div>
    )
  }
  if (user === undefined) {
    return null
  }
  return <SessionContext value={{ user, endedBy, logIn, logOut }}>{children}</SessionContext>
}
