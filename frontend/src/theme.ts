import { useEffect, useState } from 'react'

export type Theme = 'light' | 'dark'

/** The colours to use. index.html picks them at first: the saved choice, or else the computer's setting. */
export function useTheme() {
  const [theme, setTheme] = useState(document.documentElement.dataset.theme as Theme)

  useEffect(() => {
    document.documentElement.dataset.theme = theme
  }, [theme])

  // follow the computer when it switches, until the user has chosen here
  useEffect(() => {
    const computer = matchMedia('(prefers-color-scheme: light)')
    function follow() {
      if (savedTheme() === null) {
        setTheme(computer.matches ? 'light' : 'dark')
      }
    }
    computer.addEventListener('change', follow)
    return () => computer.removeEventListener('change', follow)
  }, [])

  function switchTheme() {
    const next = theme === 'light' ? 'dark' : 'light'
    setTheme(next)
    try {
      localStorage.setItem('theme', next)
    } catch {
      // storage is switched off: the choice lasts until the page is reloaded
    }
  }

  return { theme, switchTheme }
}

function savedTheme(): string | null {
  try {
    return localStorage.getItem('theme')
  } catch {
    return null
  }
}
