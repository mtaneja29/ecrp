import { afterEach, expect, test, vi } from 'vitest'
import { api, setOnSessionEnded } from '../api'

function answer(status: number, body?: object) {
  const fetchMock = vi.fn().mockResolvedValue(new Response(body && JSON.stringify(body), { status }))
  vi.stubGlobal('fetch', fetchMock)
  return fetchMock
}

afterEach(() => {
  vi.unstubAllGlobals()
  setOnSessionEnded(() => {})
})

test('a change sends the CSRF token from the cookie, a read does not', async () => {
  document.cookie = 'XSRF-TOKEN=abc-123'
  const fetchMock = answer(204)

  await api.unflag(7)
  expect(fetchMock).toHaveBeenLastCalledWith('/api/customers/7/unflag',
    expect.objectContaining({ method: 'POST', headers: { 'X-XSRF-TOKEN': 'abc-123' } }))

  await api.demoLogin()
  expect(fetchMock).toHaveBeenLastCalledWith('/api/demo', expect.objectContaining({ headers: {} }))
})

test('an error carries the explanation from the backend', async () => {
  answer(409, { detail: 'Another upload is running.' })
  await expect(api.scan()).rejects.toMatchObject({ status: 409, message: 'Another upload is running.' })
})

test('an error without an explanation, or no answer at all, still says something useful', async () => {
  answer(500)
  await expect(api.scan()).rejects.toThrow('Something went wrong on the server (error 500).')

  vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
  await expect(api.scan()).rejects.toThrow("Can't reach the server.")
})

test('401 means the login ran out, except when logging in or asking who is logged in', async () => {
  const sessionEnded = vi.fn()
  setOnSessionEnded(sessionEnded)
  answer(401, { detail: 'Wrong username or password.' })

  await expect(api.login('admin', 'wrong')).rejects.toThrow('Wrong username or password.')
  answer(401)
  await expect(api.me()).rejects.toThrow()
  expect(sessionEnded).not.toHaveBeenCalled()

  answer(401)
  await expect(api.customer('5')).rejects.toThrow()
  expect(sessionEnded).toHaveBeenCalledOnce()
})
