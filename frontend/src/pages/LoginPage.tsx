import { type FormEvent, useEffect, useState } from 'react'
import { Navigate, useLocation } from 'react-router'
import { api } from '../api'
import { isInBand } from '../bands'
import { ThemeButton } from '../components/ThemeButton'
import { focusMain } from '../focusMain'
import { useSession } from '../session'
import type { DemoLogin } from '../types'

export function LoginPage() {
  const { user, endedBy, logIn } = useSession()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [demo, setDemo] = useState<DemoLogin>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // the button only appears if the demo account is switched on
  useEffect(() => {
    api.demoLogin().then(setDemo, () => {})
  }, [])

  // the button the user clicked is gone
  useEffect(() => {
    if (endedBy !== null) {
      focusMain()
    }
  }, [endedBy])

  if (user !== null) {
    return <Navigate to={location.state?.from ?? '/'} replace />
  }

  async function submit(name: string, secret: string) {
    if (busy) {
      return
    }
    setBusy(true)
    setError(null)
    try {
      await logIn(name, secret)
    } catch (problem) {
      setError((problem as Error).message)
      setBusy(false)
    }
  }

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    submit(username, password)
  }

  return (
    <main id="main" className="login" tabIndex={-1}>
      <title>Log in | ECRP</title>
      <div className="login-side">
        <div className="login-top">
          <span className="brand">ECRP</span>
          <ThemeButton />
        </div>
        <div className="login-body">
          <h1>See which customers are about to leave</h1>
          <p>Engage Customer Retention Platform scores every customer’s churn risk and says why.</p>

          {endedBy === 'timeout' && <p className="hint" role="alert">You were logged out. Log in again to continue.</p>}

          {demo !== undefined && (
            <>
              <button type="button" className="btn wide" aria-disabled={busy}
                onClick={() => submit(demo.username, demo.password)}>
                Try the demo
              </button>
              <p className="under">No account needed. You see sample customers.</p>
              <p className="or">or log in</p>
            </>
          )}

          <form onSubmit={handleSubmit}>
            <label htmlFor="username">Username</label>
            <input id="username" autoComplete="username" autoCapitalize="none" spellCheck={false} required
              value={username} onChange={(event) => setUsername(event.target.value)} />
            <label htmlFor="password">Password</label>
            <input id="password" type="password" autoComplete="current-password" required
              value={password} onChange={(event) => setPassword(event.target.value)} />
            {error !== null && <p className="hint error" role="alert">{error}</p>}
            <button className={demo === undefined ? 'btn wide' : 'btn plain wide'} aria-disabled={busy}>
              {busy ? 'Logging in…' : 'Log in'}
            </button>
          </form>
        </div>
      </div>
      <div className="login-picture" aria-hidden="true">
        <div className="bars">
          {PICTURE.map((height, percent) => (
            <i key={percent} className={isInBand(percent, 'HIGH') ? 'bar lit' : 'bar'} style={{ height: `${height}%` }} />
          ))}
        </div>
      </div>
    </main>
  )
}

// Only a picture: the shape of the dashboard's chart with the sample customers
const PICTURE = [
  2, 11, 13, 18, 18, 18, 18, 19, 19, 21, 23, 18, 22, 20, 23, 28, 19, 32, 25, 25, 29, 33, 36, 26, 30, 42, 27,
  35, 34, 31, 29, 43, 45, 34, 40, 31, 24, 35, 46, 44, 44, 36, 27, 49, 37, 41, 47, 48, 40, 46, 45, 56, 49, 55,
  50, 69, 61, 60, 65, 61, 78, 80, 86, 72, 86, 75, 64, 72, 82, 89, 82, 51, 82, 100, 90, 73, 55, 39, 63, 82, 34,
  24, 21, 25, 16, 9, 11, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
]
