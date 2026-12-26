import { useEffect } from 'react'
import { Link, useLocation } from 'react-router'
import { toPercentStep } from '../bands'
import { money, percent } from '../format'
import type { RiskRow } from '../types'
import { BandLevel } from './BandLevel'
import { Icon } from './Icon'

interface Props {
  rows: RiskRow[]
  /** called with the customer's bar on the chart when the mouse or the keyboard is on a row, with null after */
  onMark: (percent: number | null) => void
  /** called when a customer is opened */
  onOpen: () => void
}

// On a phone the CSS turns the rows into blocks, and then browsers forget that this is a table.
// The role attributes keep it one for screen readers.
export function CustomerTable({ rows, onMark, onOpen }: Props) {
  // the customer page needs this for its link back to the same tab and page
  const list = useLocation().search

  // when the table disappears under the mouse, e.g. after a search, the browser reports no "leave"
  useEffect(() => () => onMark(null), [onMark])

  return (
    <table role="table">
      <thead role="rowgroup">
        <tr role="row">
          <th role="columnheader" className="id">Customer ID</th>
          <th role="columnheader" className="risk number">Churn risk</th>
          <th role="columnheader" className="band">Band</th>
          <th role="columnheader" className="contract">Contract</th>
          <th role="columnheader" className="months number">Months as customer</th>
          <th role="columnheader" className="bill number">Monthly bill</th>
          <th role="columnheader" className="status">Status</th>
        </tr>
      </thead>
      <tbody role="rowgroup" onPointerLeave={() => onMark(null)} onBlur={() => onMark(null)}>
        {rows.map((row) => {
          const mark = () => onMark(toPercentStep(row.churnProbability))
          const unflagged = row.actionStatus === 'UNFLAGGED'
          return (
            <tr key={row.customerId} role="row" className={unflagged ? 'unflagged' : ''}
              onPointerEnter={mark} onFocus={mark}>
              {/* the CSS stretches this link over the whole row */}
              <td role="cell" className="id">
                <Link to={`/customers/${row.customerId}`} state={{ list }} onClick={onOpen}>{row.externalId}</Link>
              </td>
              <td role="cell" className="risk number">{percent(row.churnProbability)}</td>
              <td role="cell" className="band"><BandLevel band={row.riskBand} /></td>
              <td role="cell" className="contract">{row.contract}</td>
              <td role="cell" className="months number">
                {row.tenure}<span className="phone-only">{row.tenure === 1 ? ' month' : ' months'}</span>
              </td>
              <td role="cell" className="bill number">{money(row.monthlyCharges)}</td>
              <td role="cell" className="status">
                {unflagged ? <span className="done"><Icon name="check" />Unflagged</span> : 'Pending'}
              </td>
            </tr>
          )
        })}
      </tbody>
    </table>
  )
}
