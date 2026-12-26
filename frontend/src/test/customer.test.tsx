import { fireEvent, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import type { ActionStatus } from '../types'
import { fakeBackend, loggedInAs, openPage, Refusal, review } from './backend'

/** A backend that remembers the status, as the real one does. */
function backendWithStatus(status: ActionStatus) {
  return fakeBackend({
    ...loggedInAs('DEMO'),
    'GET /customers/1': () => review(status),
    'POST /customers/1/unflag': () => { status = 'UNFLAGGED' },
    'POST /customers/1/undo-unflag': () => { status = 'PENDING' },
  })
}

test('shows the risk, the reasons and the details', async () => {
  backendWithStatus('PENDING')
  openPage('/customers/1')

  expect(await screen.findByText('57.2% churn risk')).toBeTruthy()
  expect(screen.getByText('17.07 of the 29.85 monthly bill is at risk')).toBeTruthy()
  expect(screen.getByText('Month-to-month contract')).toBeTruthy()
  expect(screen.getByText('Electronic check')).toBeTruthy()
})

test('Undo in the message takes an unflag back', async () => {
  backendWithStatus('PENDING')
  openPage('/customers/1')

  await userEvent.click(await screen.findByRole('button', { name: 'Unflag' }))
  expect(await screen.findByText('7590-VHVEG is unflagged.')).toBeTruthy()
  await screen.findByRole('button', { name: 'Undo unflag' })
  await userEvent.click(screen.getByRole('button', { name: 'Undo' }))

  expect(await screen.findByText('7590-VHVEG is pending again.')).toBeTruthy()
  expect(document.activeElement?.id).toBe('main') // the button is gone, the keyboard is not
  expect(await screen.findByRole('button', { name: 'Unflag' })).toBeTruthy()
})

test('a double-click on Unflag does not take it back', async () => {
  const calls = backendWithStatus('PENDING')
  openPage('/customers/1')

  // the way a browser reports a double-click when another button appears between the two clicks
  fireEvent.click(await screen.findByRole('button', { name: 'Unflag' }), { detail: 1 })
  fireEvent.click(await screen.findByRole('button', { name: 'Undo unflag' }), { detail: 2 })
  await screen.findByText('7590-VHVEG is unflagged.')

  expect(calls).not.toContain('POST /customers/1/undo-unflag')
})

test('an old unflag can still be undone on the page', async () => {
  const calls = backendWithStatus('UNFLAGGED')
  openPage('/customers/1')

  await userEvent.click(await screen.findByRole('button', { name: 'Undo unflag' }))

  expect(await screen.findByRole('button', { name: 'Unflag' })).toBeTruthy()
  expect(calls).toContain('POST /customers/1/undo-unflag')
})

test('the link back returns to the same tab and page', async () => {
  const calls = backendWithStatus('PENDING')
  openPage('/?band=low&page=3')

  await userEvent.click(await screen.findByRole('link', { name: '7590-VHVEG' }))
  await screen.findByText('57.2% churn risk')
  await userEvent.click(screen.getAllByRole('link', { name: 'Customers' }).at(-1)!)

  await screen.findByRole('table')
  expect(calls.at(-2)).toBe('GET /customers?band=LOW&search=&page=2')
})

test('an unknown customer leads back to the list', async () => {
  fakeBackend({ ...loggedInAs('DEMO'), 'GET /customers/9': new Refusal(404, 'No customer with id 9') })
  openPage('/customers/9')

  expect(await screen.findByRole('heading', { name: 'Customer not found' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
})
