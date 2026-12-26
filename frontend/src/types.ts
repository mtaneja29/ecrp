// What the API sends back. The same shapes are records in the backend's dto package.

export type Role = 'ADMIN' | 'AGENT' | 'DEMO'
export type RiskBand = 'HIGH' | 'MEDIUM' | 'LOW'
export type BandFilter = RiskBand | 'ALL'
export type ActionStatus = 'PENDING' | 'UNFLAGGED'

export interface User {
  username: string
  role: Role
}

export interface DemoLogin {
  username: string
  password: string
}

export interface BandCount {
  total: number
  pending: number
  revenueAtRisk: number
}

export interface DashboardCounts {
  totalCustomers: number
  all: BandCount
  high: BandCount
  medium: BandCount
  low: BandCount
}

export interface RiskRow {
  customerId: number
  externalId: string
  contract: string
  tenure: number
  monthlyCharges: number
  churnProbability: number
  riskBand: RiskBand
  actionStatus: ActionStatus
}

export interface DashboardView {
  counts: DashboardCounts
  band: BandFilter
  page: number
  totalPages: number
  totalRows: number
  rows: RiskRow[]
}

/** The pending customers at one percent of churn risk. */
export interface ChartStep {
  percent: number
  pending: number
  revenueAtRisk: number
}

export interface Customer {
  id: number
  externalId: string
  gender: string
  seniorCitizen: number
  partner: string
  dependents: string
  tenure: number
  phoneService: string
  multipleLines: string
  internetService: string
  onlineSecurity: string
  onlineBackup: string
  deviceProtection: string
  techSupport: string
  streamingTv: string
  streamingMovies: string
  contract: string
  paperlessBilling: string
  paymentMethod: string
  monthlyCharges: number
  totalCharges: number
}

export interface Prediction {
  churnProbability: number
  riskBand: RiskBand
  assessedAt: string
  actionStatus: ActionStatus
}

export interface HistoryEntry {
  action: ActionStatus
  username: string
  createdAt: string
}

export interface CustomerReview {
  customer: Customer
  prediction: Prediction
  reasons: string[]
  history: HistoryEntry[]
}

export interface UploadResult {
  receipt: {
    rowsReceived: number
    rowsLoaded: number
    rowsSkipped: number
    sampleErrors: string[]
  }
  scoringError: string | null
}
