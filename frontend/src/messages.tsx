import { createContext, type ReactNode, useCallback, useContext, useEffect, useRef, useState } from 'react'
import { Icon } from './components/Icon'
import { focusMain } from './focusMain'

const SECONDS_ON_SCREEN = 10

interface Options {
  /** adds an Undo button */
  undo?: () => Promise<void>
  /** an error stays until it is closed */
  isError?: boolean
}

type ShowMessage = (text: string, options?: Options) => void

const MessageContext = createContext<ShowMessage>(() => {})

/** Gives the function that shows a short message at the bottom of the screen. */
export function useMessage(): ShowMessage {
  return useContext(MessageContext)
}

export function MessageProvider({ children }: { children: ReactNode }) {
  const [message, setMessage] = useState<{ text: string } & Options | null>(null)

  const region = useRef<HTMLDivElement>(null)

  const showMessage = useCallback<ShowMessage>((text, options) => setMessage({ text, ...options }), [])

  useEffect(() => {
    if (message === null || message.isError) {
      return
    }
    const timer = setTimeout(close, SECONDS_ON_SCREEN * 1000)
    return () => clearTimeout(timer)
  }, [message])

  function close() {
    if (region.current!.contains(document.activeElement)) {
      focusMain()
    }
    setMessage(null)
  }

  async function undo(action: () => Promise<void>) {
    close()
    try {
      await action()
    } catch (error) {
      showMessage((error as Error).message, { isError: true })
    }
  }

  return (
    <MessageContext value={showMessage}>
      {children}
      {/* always here, even when empty: screen readers only read out changes inside a region they know */}
      <div className="messages" role="status" ref={region}>
        {message && (
          <div className={message.isError ? 'message error' : 'message'}>
            <p>{message.text}</p>
            {message.undo && <button type="button" onClick={() => undo(message.undo!)}>Undo</button>}
            <button type="button" className="close" aria-label="Close message" onClick={close}>
              <Icon name="close" />
            </button>
          </div>
        )}
      </div>
    </MessageContext>
  )
}
