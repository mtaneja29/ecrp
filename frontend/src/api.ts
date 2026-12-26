import type { BandFilter, ChartStep, CustomerReview, DashboardView, DemoLogin, UploadResult, User } from './types'

/** A refused or failed call. The message can be shown to the user as it is. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

// SessionProvider sets this, to go back to the login page when the login has run out
let onSessionEnded = () => {}
export function setOnSessionEnded(handler: () => void) {
  onSessionEnded = handler
}

// Every call to the backend goes through here. The browser sends the login cookie by itself.
async function request<T>(method: string, path: string, body?: BodyInit): Promise<T> {
  let response: Response
  try {
    response = await fetch('/api' + path, { method, body, headers: csrfHeader(method) })
  } catch {
    throw new ApiError(0, "Can't reach the server. Check that it is running, then try again.")
  }
  if (!response.ok) {
    // for these two, 401 has another meaning: wrong password, and nobody is logged in yet
    if (response.status === 401 && path !== '/login' && path !== '/me') {
      onSessionEnded()
    }
    throw new ApiError(response.status, await errorMessage(response))
  }
  // 204 means "done, nothing to tell"
  return response.status === 204 ? (undefined as T) : response.json()
}

// Spring Security refuses a change without this token. Another website can make the browser send our
// login cookie, but it can't read this one.
function csrfHeader(method: string): HeadersInit {
  if (method === 'GET') {
    return {}
  }
  const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? ''
  return { 'X-XSRF-TOKEN': token }
}

// the backend explains every error in "detail"
async function errorMessage(response: Response): Promise<string> {
  const problem = await response.json().catch(() => null)
  const text: string = problem?.detail ?? `Something went wrong on the server (error ${response.status}).`
  return text.charAt(0).toUpperCase() + text.slice(1)
}

export const api = {
  me: () => request<User>('GET', '/me'),
  // undefined = the demo account is switched off
  demoLogin: () => request<DemoLogin | undefined>('GET', '/demo'),
  login: (username: string, password: string) =>
    request<void>('POST', '/login', new URLSearchParams({ username, password })),
  logout: () => request<void>('POST', '/logout'),

  customers: (band: BandFilter, search: string, page: number) =>
    request<DashboardView>('GET', `/customers?band=${band}&search=${encodeURIComponent(search)}&page=${page}`),
  chart: () => request<ChartStep[]>('GET', '/chart'),
  customer: (id: string) => request<CustomerReview>('GET', `/customers/${encodeURIComponent(id)}`),
  unflag: (id: number) => request<void>('POST', `/customers/${id}/unflag`),
  undoUnflag: (id: number) => request<void>('POST', `/customers/${id}/undo-unflag`),

  scan: () => request<{ scored: number }>('POST', '/scan'),
  clear: () => request<void>('DELETE', '/customers'),
  upload: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return request<UploadResult>('POST', '/upload', form)
  },
}
