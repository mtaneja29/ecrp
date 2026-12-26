import { BANDS, BANDS_IN_ORDER } from '../bands'
import type { RiskBand } from '../types'

/** The name of a risk band next to three small bars, like a signal strength: one is low, three is high. */
export function BandLevel({ band }: { band: RiskBand }) {
  const filled = BANDS_IN_ORDER.indexOf(band)
  return (
    <span className={band === 'HIGH' ? 'level high' : 'level'}>
      <svg viewBox="0 0 14 14" aria-hidden="true">
        {[4, 8, 12].map((height, i) => (
          <rect key={height} className={i <= filled ? 'filled' : ''}
            x={1 + i * 4.5} y={13 - height} width="3" height={height} rx="1" />
        ))}
      </svg>
      {BANDS[band].name}
    </span>
  )
}
