import { useEffect, useRef } from 'react'
import { Navigate, NavLink, Outlet, useLocation, useNavigationType } from 'react-router'
import { focusMain } from '../focusMain'
import { useSession } from '../session'
import { useAction } from '../useAction'
import { Icon } from './Icon'
import { ThemeButton } from './ThemeButton'

/** The top bar and, below it, the page. Only for visitors who are logged in. */
export function Layout() {
  const { user, endedBy, logOut } = useSession()
  const location = useLocation()
  const { run } = useAction()
  useStartAtTheTop(location.pathname)

  if (user === null) {
    // the login page brings the visitor back here, except after a logout: the next user may be another person
    const from = endedBy === 'logout' ? undefined : location.pathname + location.search
    return <Navigate to="/login" replace state={{ from }} />
  }
  return (
    <>
      <a className="skip" href="#main">Skip to content</a>
      <header className="top">
        <div className="wrap">
          <span className="brand">ECRP</span>
          <nav aria-label="Main">
            <NavLink to="/" end>Customers</NavLink>
            {user.role === 'ADMIN' && <NavLink to="/upload">Upload</NavLink>}
          </nav>
          <div className="account">
            <span className="who">{user.username}</span>
            <ThemeButton />
            <button type="button" className="quiet log-out" aria-label="Log out" onClick={() => run(logOut)}>
              <span>Log out</span>
              <Icon name="logOut" />
            </button>
          </div>
        </div>
      </header>
      <main id="main" className="wrap" tabIndex={-1}>
        <Outlet />
      </main>
    </>
  )
}

/**
 * On a normal website a click on a link loads a new page: it starts at the top, and a screen reader begins
 * to read it. Here only a part of the page changes, so we do both ourselves.
 */
function useStartAtTheTop(pathname: string) {
  const navigationType = useNavigationType()
  // "POP" at the start = the browser loaded the page itself, so there is nothing to do for this one.
  // Coming from the login page it is "REPLACE"
  const shownPath = useRef(navigationType === 'POP' ? pathname : '')

  useEffect(() => {
    if (shownPath.current === pathname) {
      return
    }
    shownPath.current = pathname
    focusMain()
    // later, "POP" is Back or Forward: there the reader goes on where they were
    if (navigationType !== 'POP') {
      window.scrollTo(0, 0)
    }
  }, [pathname, navigationType])
}
