import { useState } from 'react'
import { ApiError } from './api'
import { useMessage } from './messages'

/** Runs what a button does: once at a time, and with a message if it fails. */
export function useAction() {
  const showMessage = useMessage()
  const [busy, setBusy] = useState(false)

  async function run(action: () => Promise<void>) {
    if (busy) {
      return
    }
    setBusy(true)
    try {
      await action()
    } catch (error) {
      // 401 = the login ran out; the login page already says so
      if (!(error instanceof ApiError && error.status === 401)) {
        showMessage((error as Error).message, { isError: true })
      }
    } finally {
      setBusy(false)
    }
  }

  return { busy, run }
}
