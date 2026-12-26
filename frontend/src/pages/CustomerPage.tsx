import { Link, useLocation, useParams } from 'react-router'
import { api } from '../api'
import { BANDS, BANDS_IN_ORDER, isInBand, toPercentStep } from '../bands'
import { BandLevel } from '../components/BandLevel'
import { Icon } from '../components/Icon'
import { LoadProblem } from '../components/LoadProblem'
import { dateTime, money, percent, plural } from '../format'
import { useMessage } from '../messages'
import type { Customer, CustomerReview, HistoryEntry, Prediction } from '../types'
import { useAction } from '../useAction'
import { reloadAll, useLoad } from '../useLoad'

export function CustomerPage() {
  const id = useParams().id!
  const { data, error, reload } = useLoad(() => api.customer(id), id)
  // the table passes on which tab and page it showed
  const list: string = useLocation().state?.list ?? ''

  return (
    <>
      <title>{`${data?.customer.externalId ?? 'Customer'} | ECRP`}</title>
      <Link className="back" to={'/' + list}><Icon name="back" />Customers</Link>
      {error?.status === 404 || error?.status === 400
        ? <CustomerNotFound />
        : error !== null
          ? <LoadProblem message={error.message} onRetry={reload} />
          : data === null
            ? <p className="notice late">Loading customer…</p>
            : <Review review={data} />}
    </>
  )
}

function CustomerNotFound() {
  return (
    <div className="notice">
      <h1>Customer not found</h1>
      <p>They may have been replaced by a newer upload.</p>
      <Link className="btn" to="/">Go to Customers</Link>
    </div>
  )
}

function Review({ review }: { review: CustomerReview }) {
  const { customer, prediction, reasons, history } = review
  return (
    <>
      <div className="head">
        <h1>{customer.externalId}</h1>
        <UnflagButton id={customer.id} name={customer.externalId} status={prediction.actionStatus} />
      </div>
      <div className="frame">
        <Risk prediction={prediction} monthlyCharges={customer.monthlyCharges} />
        <div className="columns">
          <section>
            <h2>What raises the risk</h2>
            <ul className="reasons">
              {reasons.map((reason) => <li key={reason}>{reason}</li>)}
            </ul>
          </section>
          <section>
            <h2>What was done</h2>
            <History entries={history} status={prediction.actionStatus} />
          </section>
        </div>
        <Details customer={customer} />
      </div>
    </>
  )
}

function UnflagButton({ id, name, status }: { id: number; name: string; status: Prediction['actionStatus'] }) {
  const { busy, run } = useAction()
  const showMessage = useMessage()

  async function unflag() {
    await api.unflag(id)
    showMessage(`${name} is unflagged.`, { undo })
    reloadAll()
  }

  async function undo() {
    await api.undoUnflag(id)
    showMessage(`${name} is pending again.`)
    reloadAll()
  }

  if (status === 'PENDING') {
    return <button type="button" className="btn" aria-disabled={busy} onClick={() => run(unflag)}>Unflag</button>
  }
  return (
    <button type="button" className="btn plain" aria-disabled={busy}
      // this button appears where "Unflag" was, so the second half of a double-click must not count
      onClick={(event) => event.detail < 2 && run(undo)}>
      Undo unflag
    </button>
  )
}

function Risk({ prediction, monthlyCharges }: { prediction: Prediction; monthlyCharges: number }) {
  const { churnProbability, riskBand, assessedAt, actionStatus } = prediction
  const reached = toPercentStep(churnProbability)
  return (
    <section className="risk-scale" aria-label="Churn risk">
      <p className="big">{percent(churnProbability)} churn risk</p>
      <p className="facts">
        <BandLevel band={riskBand} />
        <span>
          {actionStatus === 'PENDING'
            ? `${money(monthlyCharges * churnProbability)} of the ${money(monthlyCharges)} monthly bill is at risk`
            : 'Unflagged, so the bill no longer counts as revenue at risk'}
        </span>
        <span>Scored {dateTime(assessedAt)}</span>
      </p>
      {/* a hundred ticks, lit up to this customer's risk; the text above says the same */}
      <div className="ticks" aria-hidden="true">
        {Array.from({ length: 100 }, (_, tick) => (
          <i key={tick} className={tick > reached ? '' : isInBand(tick, riskBand) ? 'lit' : 'passed'} />
        ))}
      </div>
      <div className="tick-labels" aria-hidden="true">
        {BANDS_IN_ORDER.map((band) => (
          <span key={band} className={band === riskBand ? 'lit' : ''}>{BANDS[band].name} <span>{BANDS[band].range}</span></span>
        ))}
      </div>
    </section>
  )
}

function History({ entries, status }: { entries: HistoryEntry[]; status: Prediction['actionStatus'] }) {
  if (entries.length === 0) {
    return (
      <p className="muted">
        {status === 'PENDING'
          ? 'Nothing yet. Unflag this customer once someone has dealt with them.'
          : 'Unflagged before the history was kept.'}
      </p>
    )
  }
  return (
    <ol className="history">
      {entries.map((entry) => (
        <li key={entry.createdAt + entry.action}>
          <span>{entry.action === 'UNFLAGGED' ? 'Unflagged' : 'Unflag undone'} by {entry.username}</span>
          <time dateTime={entry.createdAt}>{dateTime(entry.createdAt)}</time>
        </li>
      ))}
    </ol>
  )
}

function Details({ customer }: { customer: Customer }) {
  return (
    <div className="columns details">
      <Facts title="Account" facts={[
        ['Customer for', plural(customer.tenure, 'month')],
        ['Contract', customer.contract],
        ['Monthly bill', money(customer.monthlyCharges)],
        ['Billed so far', money(customer.totalCharges)],
        ['Payment', customer.paymentMethod],
        ['Paperless billing', customer.paperlessBilling],
      ]} />
      <Facts title="Services" facts={[
        ['Phone', customer.phoneService],
        ['Multiple lines', customer.multipleLines],
        ['Internet', customer.internetService],
        ['Online security', customer.onlineSecurity],
        ['Online backup', customer.onlineBackup],
        ['Device protection', customer.deviceProtection],
        ['Tech support', customer.techSupport],
        ['Streaming TV', customer.streamingTv],
        ['Streaming movies', customer.streamingMovies],
      ]} />
      <Facts title="Person" facts={[
        ['Gender', customer.gender],
        ['Senior citizen', customer.seniorCitizen === 1 ? 'Yes' : 'No'],
        ['Partner', customer.partner],
        ['Dependents', customer.dependents],
      ]} />
    </div>
  )
}

function Facts({ title, facts }: { title: string; facts: [string, string][] }) {
  return (
    <section>
      <h2>{title}</h2>
      <dl className="facts-list">
        {facts.map(([name, value]) => (
          <div key={name}>
            <dt>{name}</dt>
            {/* "No", "No phone service" and "No internet service" step back, so what the customer has stands out */}
            <dd className={value.startsWith('No') ? 'muted' : ''}>{value}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}
