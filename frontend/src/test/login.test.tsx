import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { fakeBackend, loggedInAs, openPage, Refusal } from './backend'

test('the demo button logs in and opens the page the visitor came for', async () => {
  let loggedIn = false
  fakeBackend({
    ...loggedInAs('DEMO'),
    'GET /me': () => (loggedIn ? { username: 'demo', role: 'DEMO' } : new Refusal(401)),
    'GET /demo': { username: 'demo', password: 'demo-password' },
    'POST /login': () => { loggedIn = true },
  })
  openPage('/customers/1')

  await userEvent.click(await screen.findByRole('button', { name: 'Try the demo' }))

  expect(await screen.findByRole('heading', { name: '7590-VHVEG' })).toBeTruthy()
  expect(document.activeElement?.id).toBe('main') // not lost with the login button
})

test('without a demo account there is no demo button', async () => {
  fakeBackend({ 'GET /me': new Refusal(401), 'GET /demo': undefined })
  openPage('/')

  await screen.findByRole('button', { name: 'Log in' })
  expect(screen.queryByRole('button', { name: 'Try the demo' })).toBeNull()
})

test('a wrong password says so and keeps what was typed', async () => {
  fakeBackend({
    'GET /me': new Refusal(401),
    'GET /demo': undefined,
    'POST /login': new Refusal(401, 'Wrong username or password.'),
  })
  openPage('/')

  await userEvent.type(await screen.findByLabelText('Username'), 'admin')
  await userEvent.type(screen.getByLabelText('Password'), 'wrong{Enter}')

  expect((await screen.findByRole('alert')).textContent).toBe('Wrong username or password.')
  expect(screen.getByLabelText<HTMLInputElement>('Username').value).toBe('admin')
})

test('a login that ran out leads to the login page, which says why', async () => {
  fakeBackend({ ...loggedInAs('AGENT'), 'GET /demo': undefined, 'POST /customers/1/unflag': new Refusal(401) })
  openPage('/customers/1')

  await userEvent.click(await screen.findByRole('button', { name: 'Unflag' }))

  expect(await screen.findByText(/You were logged out/)).toBeTruthy()
})

test('after a logout the next user starts fresh: at the customers and without old messages', async () => {
  let user: string | null = 'ADMIN'
  fakeBackend({
    ...loggedInAs('ADMIN'),
    'GET /me': () => (user === null ? new Refusal(401) : { username: user.toLowerCase(), role: user }),
    'GET /demo': { username: 'demo', password: 'demo-password' },
    'POST /logout': () => { user = null },
    'POST /login': () => { user = 'DEMO' },
    'DELETE /customers': new Refusal(409, 'Another upload is running.'),
  })
  openPage('/upload')

  await userEvent.click(await screen.findByRole('button', { name: 'Clear all data' }))
  await userEvent.click(screen.getAllByRole('button', { name: 'Clear all data' }).at(-1)!)
  await screen.findByText('Another upload is running.')
  await userEvent.click(await screen.findByRole('button', { name: 'Log out' }))
  await userEvent.click(await screen.findByRole('button', { name: 'Try the demo' }))

  expect(await screen.findByRole('heading', { name: 'Customers' })).toBeTruthy()
  expect(screen.queryByText(/You were logged out/)).toBeNull()
  expect(screen.queryByText('Another upload is running.')).toBeNull()
})
