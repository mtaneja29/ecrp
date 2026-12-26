import { type PointerEvent, useState } from 'react'
import { bandOf, BANDS, BANDS_IN_ORDER, isInBand } from '../bands'
import { plural, whole } from '../format'
import type { BandFilter, ChartStep, DashboardCounts, RiskBand } from '../types'

const ALL_PERCENTS = Array.from({ length: 100 }, (_, percent) => percent)

interface Props {
  steps: ChartStep[]
  counts: DashboardCounts
  /** this band is lit */
  band: BandFilter
  /** the bar of the customer the mouse is on in the table */
  markedPercent: number | null
  onChoose: (band: RiskBand) => void
}

/**
 * One bar for every percent of churn risk, as high as the monthly revenue at risk there.
 * A click on a bar or on a band's numbers chooses that band, like the buttons under the chart, which also
 * work with the keyboard.
 */
export function RiskChart({ steps, counts, band, markedPercent, onChoose }: Props) {
  const [hovered, setHovered] = useState<number | null>(null)
  const stepByPercent = new Map(steps.map((step) => [step.percent, step]))
  const highest = Math.max(1, ...steps.map((step) => step.revenueAtRisk))

  function percentAt(event: PointerEvent | React.MouseEvent) {
    const chart = event.currentTarget.getBoundingClientRect()
    return Math.min(99, Math.max(0, Math.floor((event.clientX - chart.left) / chart.width * 100)))
  }

  return (
    <div className={band === 'ALL' ? 'chart all' : 'chart'}>
      <div className="finding" aria-live="polite">
        <p>{finding(counts, band)}</p>
        <p>Revenue at risk is the monthly bill times the churn risk, for customers still pending.</p>
      </div>
      <div className="chart-area"
        onPointerMove={(event) => event.pointerType === 'mouse' && setHovered(percentAt(event))}
        onPointerLeave={() => setHovered(null)}>
        <div className="bars" role="img" aria-label="Monthly revenue at risk by churn risk"
          onClick={(event) => onChoose(bandOf(percentAt(event)))}>
          {ALL_PERCENTS.map((percent) => {
            const revenue = stepByPercent.get(percent)?.revenueAtRisk ?? 0
            const lit = isInBand(percent, band) ? ' lit' : ''
            const marked = percent === hovered || percent === markedPercent ? ' marked' : ''
            // at least 2px, so that a small amount doesn't look like none
            const height = revenue === 0 ? 0 : `max(2px, ${revenue / highest * 90}%)`
            return <i key={percent} className={'bar' + lit + marked} style={{ height }} />
          })}
        </div>
        {hovered !== null && <Tip percent={hovered} step={stepByPercent.get(hovered)} />}
        <dl className="band-keys">
          {BANDS_IN_ORDER.map((key) => {
            const count = counts[key.toLowerCase() as 'low' | 'medium' | 'high']
            return (
              <div key={key} className={key === band ? 'band-key lit' : 'band-key'} onClick={() => onChoose(key)}>
                <dt>{BANDS[key].name} <span>{BANDS[key].range}</span></dt>
                <dd><b>{whole(count.revenueAtRisk)}</b> at risk</dd>
                <dd>{whole(count.pending)}<span> of {whole(count.total)}</span> pending</dd>
              </div>
            )
          })}
        </dl>
      </div>
    </div>
  )
}

function Tip({ percent, step }: { percent: number; step: ChartStep | undefined }) {
  // to the right of the bar; for the last bars to the left, or it would leave the chart
  const place = percent < 80 ? { left: `calc(${percent + 1}% + 8px)` } : { right: `calc(${100 - percent}% + 8px)` }
  return (
    <div className="tip" style={place}>
      <b>{percent} to {percent + 1}% churn risk</b>
      {step === undefined
        ? <p>No pending customers</p>
        : <><p><b>{whole(step.revenueAtRisk)}</b> a month at risk</p><p>{plural(step.pending, 'pending customer')}</p></>}
    </div>
  )
}

/** The chart in one sentence. */
function finding(counts: DashboardCounts, band: BandFilter): string {
  const { all } = counts
  if (all.pending === 0) {
    return 'No monthly revenue is at risk: every customer is unflagged.'
  }
  if (band === 'ALL') {
    return `${plural(all.pending, 'pending customer')} put ${whole(all.revenueAtRisk)} of monthly revenue at risk.`
  }
  const chosen = counts[band.toLowerCase() as 'low' | 'medium' | 'high']
  const name = BANDS[band].name.toLowerCase()
  if (chosen.total === 0) {
    return `No customers are at ${name} risk.`
  }
  return `The ${share(chosen.total, all.total)} of customers at ${name} risk hold `
    + `${share(chosen.revenueAtRisk, all.revenueAtRisk)} of the monthly revenue at risk.`
}

function share(part: number, total: number): string {
  const percent = total === 0 ? 0 : part / total * 100
  // 0.3% must not become 0%
  return (percent > 0 && percent < 1 ? Math.max(0.1, percent).toFixed(1) : Math.round(percent)) + '%'
}
