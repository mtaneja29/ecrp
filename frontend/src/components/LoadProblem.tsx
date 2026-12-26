/** Shown in place of data that couldn't be loaded. */
export function LoadProblem({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div className="notice" role="alert">
      <p>{message}</p>
      <button type="button" className="btn plain" onClick={onRetry}>Try again</button>
    </div>
  )
}
