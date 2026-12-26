import { render } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { vi } from 'vitest'
import { App } from '../App'
import type { ActionStatus, BandCount, CustomerReview, DashboardView, RiskBand, RiskRow, Role } from '../types'

/** An answer with a status other than 200, e.g. new Refusal(409, 'Another upload is running.') */
export class Refusal {
  constructor(readonly status: number, readonly detail?: string) {}
}

type Answers = Record<string, unknown>

/**
 * Stands in for the backend: answers "GET /customers" and so on with the given data, or calls it if it is a
 * function. Returns the list of calls so far, such as "GET /customers?band=HIGH&search=&page=0".
 */
export function fakeBackend(answers: Answers): string[] {
  const calls: string[] = []
  vi.stubGlobal('fetch', async (url: string, options: RequestInit) => {
    const path = url.replace('/api', '')
    calls.push(`${options.method} ${path}`)
    const key = `${options.method} ${path.split('?')[0]}`
    if (!(key in answers)) {
      throw new Error('The test has no answer for ' + key)
    }
    const saved = answers[key]
    const answer = typeof saved === 'function' ? await saved(path) : saved
    if (answer instanceof Refusal) {
      return new Response(JSON.stringify({ detail: answer.detail }), { status: answer.status })
    }
    return answer === undefined ? new Response(null, { status: 204 }) : Response.json(answer)
  })
  return calls
}

/** Opens the website at an address. */
export function openPage(address: string) {
  return render(<MemoryRouter initialEntries={[address]}><App /></MemoryRouter>)
}

/** What a logged-in visitor needs on every page. */
export function loggedInAs(role: Role): Answers {
  return {
    'GET /me': { username: role.toLowerCase(), role },
    'GET /customers': list([row('7590-VHVEG')]),
    'GET /chart': [{ percent: 57, pending: 1, revenueAtRisk: 17.07 }],
    'GET /customers/1': review('PENDING'),
  }
}

export function row(externalId: string, riskBand: RiskBand = 'HIGH'): RiskRow {
  return {
    customerId: 1, externalId, contract: 'Month-to-month', tenure: 1, monthlyCharges: 29.85,
    churnProbability: 0.572, riskBand, actionStatus: 'PENDING',
  }
}

export function list(rows: RiskRow[], change: Partial<DashboardView> = {}): DashboardView {
  const none: BandCount = { total: 0, pending: 0, revenueAtRisk: 0 }
  const everyone: BandCount = { total: rows.length, pending: rows.length, revenueAtRisk: 17.07 * rows.length }
  return {
    counts: { totalCustomers: rows.length, all: everyone, high: everyone, medium: none, low: none },
    band: 'HIGH', page: 0, totalPages: 1, totalRows: rows.length, rows, ...change,
  }
}

export function review(actionStatus: ActionStatus): CustomerReview {
  return {
    customer: {
      id: 1, externalId: '7590-VHVEG', gender: 'Female', seniorCitizen: 0, partner: 'Yes', dependents: 'No',
      tenure: 1, phoneService: 'No', multipleLines: 'No phone service', internetService: 'DSL',
      onlineSecurity: 'No', onlineBackup: 'Yes', deviceProtection: 'No', techSupport: 'No', streamingTv: 'No',
      streamingMovies: 'No', contract: 'Month-to-month', paperlessBilling: 'Yes',
      paymentMethod: 'Electronic check', monthlyCharges: 29.85, totalCharges: 29.85,
    },
    prediction: { churnProbability: 0.572, riskBand: 'HIGH', assessedAt: '2026-12-26T06:46:38Z', actionStatus },
    reasons: ['Month-to-month contract'],
    history: [],
  }
}
