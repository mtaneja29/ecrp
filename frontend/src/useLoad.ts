import { useCallback, useEffect, useState } from 'react'
import type { ApiError } from './api'

// one entry for every useLoad that is on the screen
const reloaders = new Set<() => void>()

/** Call this after changing something, so that everything on the screen loads its data again. */
export function reloadAll() {
  reloaders.forEach((reload) => reload())
}

/**
 * Loads data when a component appears, and again when `key` changes.
 * While the next data is on its way, the old data stays, so the page doesn't jump.
 */
export function useLoad<T>(load: () => Promise<T>, key: string) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<ApiError | null>(null)
  const [loading, setLoading] = useState(true)
  const [reloads, setReloads] = useState(0)

  useEffect(() => {
    // if the key changes before the answer is here, that answer is for the wrong page: ignore it
    let outdated = false
    setLoading(true)
    load()
      .then((result) => {
        if (!outdated) {
          setData(result)
          setError(null)
        }
      })
      .catch((problem: ApiError) => {
        if (!outdated) setError(problem)
      })
      .finally(() => {
        if (!outdated) setLoading(false)
      })
    return () => {
      outdated = true
    }
    // `load` is a new function on every render, so it can't be in this list; `key` says when it matters
  }, [key, reloads])

  const reload = useCallback(() => setReloads((n) => n + 1), [])
  useEffect(() => {
    reloaders.add(reload)
    return () => {
      reloaders.delete(reload)
    }
  }, [reload])

  return { data, error, loading, reload }
}
