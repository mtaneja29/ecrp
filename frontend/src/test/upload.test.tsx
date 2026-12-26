import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { fakeBackend, loggedInAs, openPage, Refusal } from './backend'

const csv = new File(['customerID'], 'customers.csv', { type: 'text/csv' })

async function upload(answer: unknown) {
  fakeBackend({ ...loggedInAs('ADMIN'), 'POST /upload': answer })
  openPage('/upload')
  await userEvent.upload(await screen.findByLabelText(/Choose a CSV file/), csv)
  await userEvent.click(screen.getByRole('button', { name: 'Upload' }))
}

test('after an upload the receipt says what was loaded and what was skipped', async () => {
  await upload({
    receipt: { rowsReceived: 40, rowsLoaded: 38, rowsSkipped: 2, sampleErrors: ['Row 8: blank TotalCharges', 'Row 17: blank TotalCharges'] },
    scoringError: null,
  })

  expect(await screen.findByRole('heading', { name: '38 customers loaded and scored' })).toBeTruthy()
  expect(screen.getByText('2 of 40 rows skipped:')).toBeTruthy()
  expect(screen.getByText('Row 17: blank TotalCharges')).toBeTruthy()
})

test('an upload that ends after the admin has left the page still refreshes the list', async () => {
  let finishUpload = () => {}
  const calls = fakeBackend({
    ...loggedInAs('ADMIN'),
    'POST /upload': () => new Promise((resolve) => {
      finishUpload = () => resolve({
        receipt: { rowsReceived: 1, rowsLoaded: 1, rowsSkipped: 0, sampleErrors: [] }, scoringError: null,
      })
    }),
  })
  openPage('/upload')
  await userEvent.upload(await screen.findByLabelText(/Choose a CSV file/), csv)
  await userEvent.click(screen.getByRole('button', { name: 'Upload' }))
  await userEvent.click(screen.getByRole('link', { name: 'Customers' }))
  await screen.findByRole('table')

  finishUpload()

  await waitFor(() => expect(calls.filter((call) => call.startsWith('GET /customers?'))).toHaveLength(2))
})

test('a failed scoring does not look like a failed upload', async () => {
  await upload({
    receipt: { rowsReceived: 1, rowsLoaded: 1, rowsSkipped: 0, sampleErrors: [] },
    scoringError: 'the ML service is unreachable - is it running?',
  })

  expect(await screen.findByRole('heading', { name: '1 customer loaded, but not scored' })).toBeTruthy()
  expect(screen.getByText(/the ML service is unreachable/)).toBeTruthy()
})

test('a refused file shows the reason and stays chosen', async () => {
  await upload(new Refusal(400, 'CSV is missing required columns: [tenure]'))

  expect(await screen.findByText('CSV is missing required columns: [tenure]')).toBeTruthy()
  expect(screen.getByText('customers.csv')).toBeTruthy()
})

test('all data is only deleted after a yes', async () => {
  const calls = fakeBackend({ ...loggedInAs('ADMIN'), 'DELETE /customers': undefined })
  openPage('/upload')

  await userEvent.click(await screen.findByRole('button', { name: 'Clear all data' }))
  await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  expect(calls).not.toContain('DELETE /customers')

  await userEvent.click(screen.getByRole('button', { name: 'Clear all data' }))
  await userEvent.click(screen.getAllByRole('button', { name: 'Clear all data' }).at(-1)!)
  expect(await screen.findByText('All customer data is deleted.')).toBeTruthy()
  expect(calls).toContain('DELETE /customers')
})

test.each(['AGENT', 'DEMO'] as const)('%s cannot upload', async (role) => {
  fakeBackend(loggedInAs(role))
  openPage('/upload')

  expect(await screen.findByRole('heading', { name: 'Only the admin can upload' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Upload' })).toBeNull()
})
