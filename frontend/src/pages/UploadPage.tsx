import { type DragEvent, type FormEvent, useState } from 'react'
import { Link } from 'react-router'
import { api } from '../api'
import { ConfirmDialog } from '../components/ConfirmDialog'
import { plural, whole } from '../format'
import { useMessage } from '../messages'
import { useSession } from '../session'
import type { UploadResult } from '../types'
import { useAction } from '../useAction'
import { reloadAll } from '../useLoad'

const MAX_MB = 600 // spring.servlet.multipart.max-file-size in the backend's application.properties

// REQUIRED_COLUMNS in the backend's UploadServiceImpl
const COLUMNS = [
  'customerID', 'gender', 'SeniorCitizen', 'Partner', 'Dependents', 'tenure', 'PhoneService', 'MultipleLines',
  'InternetService', 'OnlineSecurity', 'OnlineBackup', 'DeviceProtection', 'TechSupport', 'StreamingTV',
  'StreamingMovies', 'Contract', 'PaperlessBilling', 'PaymentMethod', 'MonthlyCharges', 'TotalCharges',
]

export function UploadPage() {
  const { user } = useSession()
  if (user?.role !== 'ADMIN') {
    return (
      <div className="notice">
        <title>Upload | ECRP</title>
        <h1>Only the admin can upload</h1>
        <p>Your account can look at the customers and unflag them.</p>
        <Link className="btn" to="/">Go to Customers</Link>
      </div>
    )
  }
  return (
    <>
      <title>Upload | ECRP</title>
      <div className="head"><h1>Upload customers</h1></div>
      <div className="frame">
        <div className="columns upload">
          <UploadForm />
          <section>
            <h2>Columns the file needs</h2>
            <p>In any order. A row with a missing or wrong value is skipped, and you see which.</p>
            <ul className="column-names">
              {COLUMNS.map((column) => <li key={column}>{column}</li>)}
            </ul>
          </section>
        </div>
        <ClearData />
      </div>
    </>
  )
}

function UploadForm() {
  const [file, setFile] = useState<File | null>(null)
  const [draggedOver, setDraggedOver] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const [result, setResult] = useState<UploadResult | null>(null)
  const [busy, setBusy] = useState(false)

  function choose(chosen: File | undefined) {
    if (chosen === undefined || busy) {
      return
    }
    const tooLarge = chosen.size > MAX_MB * 1024 * 1024
    setFile(tooLarge ? null : chosen)
    setProblem(tooLarge ? `${chosen.name} is too large. The limit is ${MAX_MB} MB.` : null)
    setResult(null)
  }

  function drop(event: DragEvent) {
    event.preventDefault() // otherwise the browser leaves the page and opens the file
    setDraggedOver(false)
    choose(event.dataTransfer.files[0])
  }

  async function upload(event: FormEvent) {
    event.preventDefault()
    if (busy) {
      return
    }
    if (file === null) {
      setProblem('Choose a file first.')
      return
    }
    setBusy(true)
    setProblem(null)
    try {
      setResult(await api.upload(file))
      setFile(null)
      reloadAll() // the admin may have gone to another page in the meantime
    } catch (error) {
      setProblem((error as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={upload}>
      <h2>Customer file</h2>
      <p>Every customer in the file gets a churn risk. The file replaces all current customers, their scores and their history.</p>
      <label className={draggedOver ? 'drop over' : 'drop'}
        onDragOver={(event) => { event.preventDefault(); setDraggedOver(true) }}
        onDragLeave={() => setDraggedOver(false)}
        onDrop={drop}>
        {/* value="" lets the same file be chosen again, e.g. after correcting it */}
        <input type="file" accept=".csv" value="" disabled={busy} aria-describedby="upload-problem"
          onChange={(event) => choose(event.target.files?.[0])} />
        <b>{file === null ? 'Choose a CSV file' : file.name}</b>
        <span>{file === null ? 'or drop it here' : fileSize(file.size) + '. Click to choose another file.'}</span>
      </label>
      <p id="upload-problem" className="hint error" role="alert" hidden={problem === null}>{problem}</p>
      <button className="btn" aria-disabled={busy}>{busy ? 'Uploading and scoring…' : 'Upload'}</button>
      <div role="status">{result !== null && <Receipt result={result} />}</div>
    </form>
  )
}

function Receipt({ result: { receipt, scoringError } }: { result: UploadResult }) {
  return (
    <div className="receipt">
      <h2>{plural(receipt.rowsLoaded, 'customer')} loaded{scoringError === null ? ' and scored' : ', but not scored'}</h2>
      {scoringError !== null && <p>The scoring failed ({scoringError}). You can re-run predictions on the Customers page.</p>}
      {receipt.rowsSkipped > 0 && (
        <>
          <p>{whole(receipt.rowsSkipped)} of {plural(receipt.rowsReceived, 'row')} skipped
            {receipt.rowsSkipped > receipt.sampleErrors.length ? '. The first ones:' : ':'}</p>
          <ul>{receipt.sampleErrors.map((error) => <li key={error}>{error}</li>)}</ul>
        </>
      )}
      <Link className="btn plain" to="/">See the customers</Link>
    </div>
  )
}

function ClearData() {
  const [asking, setAsking] = useState(false)
  const { busy, run } = useAction()
  const showMessage = useMessage()

  async function clear() {
    await api.clear()
    showMessage('All customer data is deleted.')
    reloadAll()
  }

  return (
    <section className="clear">
      <h2>Clear all data</h2>
      <p>Deletes every customer with their score and history. The login accounts stay.</p>
      <button type="button" className="btn plain danger-text" aria-disabled={busy} onClick={() => busy || setAsking(true)}>
        {busy ? 'Deleting…' : 'Clear all data'}
      </button>
      {asking && (
        <ConfirmDialog title="Clear all data?" action="Clear all data"
          onConfirm={() => run(clear)} onClose={() => setAsking(false)}>
          <p>This deletes all customers, their scores and their history. You can’t undo it.</p>
        </ConfirmDialog>
      )}
    </section>
  )
}

function fileSize(bytes: number): string {
  return bytes < 1024 * 1024 ? `${whole(Math.max(1, bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`
}
