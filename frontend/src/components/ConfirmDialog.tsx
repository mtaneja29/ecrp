import { type ReactNode, useEffect, useRef } from 'react'

interface Props {
  title: string
  children: ReactNode
  /** the text on the button that goes ahead */
  action: string
  onConfirm: () => void
  /** the dialog is closed, whatever the answer was */
  onClose: () => void
}

/** Asks before something that can't be undone. Show it to open it, remove it to close it. */
export function ConfirmDialog({ title, children, action, onConfirm, onClose }: Props) {
  const dialog = useRef<HTMLDialogElement>(null)

  // showModal() makes the browser keep the keyboard inside, close on Escape and dim the page behind
  useEffect(() => dialog.current!.showModal(), [])

  function confirm() {
    dialog.current!.close() // also puts the keyboard back on the button that opened the dialog
    onConfirm()
  }

  return (
    <dialog ref={dialog} aria-labelledby="dialog-title" onClose={onClose}>
      <h2 id="dialog-title">{title}</h2>
      {children}
      <div className="buttons">
        {/* first in line, so Enter pressed too early cancels */}
        <button type="button" className="btn plain" onClick={() => dialog.current!.close()}>Cancel</button>
        <button type="button" className="btn danger" onClick={confirm}>{action}</button>
      </div>
    </dialog>
  )
}
