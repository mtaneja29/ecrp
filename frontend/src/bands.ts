import type { BandFilter, RiskBand } from './types'

// The limits come from the model: risk_bands in ml-service/model_meta.json. After a retrain, check them here.
export const BANDS: Record<RiskBand, { name: string; range: string; from: number; to: number }> = {
  LOW: { name: 'Low', range: 'under 13%', from: 0, to: 13 },
  MEDIUM: { name: 'Medium', range: '13 to 53%', from: 13, to: 53 },
  HIGH: { name: 'High', range: '53% and up', from: 53, to: 100 },
}

/** From left to right, as on the chart. */
export const BANDS_IN_ORDER: RiskBand[] = ['LOW', 'MEDIUM', 'HIGH']

/** Is this percent of churn risk in that band? */
export function isInBand(percent: number, band: BandFilter): boolean {
  return band === 'ALL' || (percent >= BANDS[band].from && percent < BANDS[band].to)
}

export function bandOf(percent: number): RiskBand {
  return BANDS_IN_ORDER.find((band) => isInBand(percent, band)) ?? 'HIGH'
}

/** 0.539 -> 53: the bar on the chart that a customer belongs to. */
export function toPercentStep(probability: number): number {
  // computers store 0.57 as slightly less than 0.57, so first round to the 4 decimals the database keeps
  return Math.min(99, Math.floor(Math.round(probability * 10000) / 100))
}
