import { useEffect, useRef, useState } from 'react'
import { Icon } from './Icon'

const WAIT_MS = 300

/** Searches while you type, but only after a short pause, not for every letter. */
export function SearchBox({ value, onSearch }: { value: string; onSearch: (search: string) => void }) {
  const [text, setText] = useState(value)
  const timer = useRef<number>(undefined)
  const searched = useRef(value)

  // Back or a link can change the search too: then show it here. Our own search must not come back
  // into the box, because by then the user may have typed more
  useEffect(() => {
    if (value !== searched.current) {
      searched.current = value
      setText(value)
    }
  }, [value])

  useEffect(() => () => clearTimeout(timer.current), [])

  function type(next: string) {
    setText(next)
    clearTimeout(timer.current)
    timer.current = window.setTimeout(() => search(next), WAIT_MS)
  }

  function search(next: string) {
    clearTimeout(timer.current)
    if (next.trim() !== searched.current) {
      searched.current = next.trim()
      onSearch(next.trim())
    }
  }

  return (
    <label className="search">
      <span className="hidden-label">Find by customer ID</span>
      <Icon name="search" />
      <input type="search" placeholder="Find by customer ID" autoComplete="off" spellCheck={false}
        maxLength={32} value={text} onChange={(event) => type(event.target.value)}
        onBlur={() => search(text)} /* whoever clicks elsewhere has finished typing */ />
    </label>
  )
}
