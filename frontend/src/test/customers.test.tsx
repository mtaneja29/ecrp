import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test, vi } from 'vitest'
import { fakeBackend, list, loggedInAs, openPage, Refusal, row } from './backend'

test('shows the high-risk customers first, with the chart in one sentence', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/')

  expect(await screen.findByRole('link', { name: '7590-VHVEG' })).toBeTruthy()
  expect(screen.getByText('57.2%')).toBeTruthy()
  expect(screen.getByText('The 100% of customers at high risk hold 100% of the monthly revenue at risk.')).toBeTruthy()
  expect(calls).toContain('GET /customers?band=HIGH&search=&page=0')
})

test('the address says which tab, search and page to show', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/?band=low&search=vh%25&page=3')

  await screen.findByRole('table')
  expect(calls).toContain('GET /customers?band=LOW&search=vh%25&page=2')
  expect(screen.getByRole('button', { name: 'Low' }).getAttribute('aria-pressed')).toBe('true')
  expect(screen.getByLabelText<HTMLInputElement>('Find by customer ID').value).toBe('vh%')
})

test('an address that makes no sense shows the first page of the high-risk customers', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/?band=banana&page=-4')

  await screen.findByRole('table')
  expect(calls).toContain('GET /customers?band=HIGH&search=&page=0')
})

test('typing searches everyone once, after a pause; a tab then narrows it down', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/?page=2')

  await userEvent.type(await screen.findByLabelText('Find by customer ID'), ' vhv')
  await waitFor(() => expect(calls.at(-1)).toBe('GET /customers?band=ALL&search=vhv&page=0'))
  expect(calls.filter((call) => call.startsWith('GET /customers?'))).toHaveLength(2)

  await userEvent.click(screen.getByRole('button', { name: 'Medium' }))
  await waitFor(() => expect(calls.at(-1)).toBe('GET /customers?band=MEDIUM&search=vhv&page=0'))
})

test('a tab clicked right after typing keeps both the tab and the search', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/')

  await userEvent.type(await screen.findByLabelText('Find by customer ID'), 'vhv')
  await userEvent.click(screen.getByRole('button', { name: 'Low' })) // sooner than the pause

  await waitFor(() => expect(calls.at(-1)).toBe('GET /customers?band=LOW&search=vhv&page=0'))
})

test('typing something and deleting it again changes nothing', async () => {
  const calls = fakeBackend(loggedInAs('AGENT'))
  openPage('/')

  await userEvent.type(await screen.findByLabelText('Find by customer ID'), 'v{Backspace}')
  await userEvent.tab()

  expect(calls.filter((call) => call.startsWith('GET /customers?'))).toHaveLength(1)
  expect(screen.getByRole('button', { name: 'High' }).getAttribute('aria-pressed')).toBe('true')
})

test('a search without a result offers to look in all bands', async () => {
  const calls = fakeBackend({
    ...loggedInAs('AGENT'),
    'GET /customers': (path: string) => list([row('7590-VHVEG')], path.includes('band=LOW') ? { rows: [] } : {}),
  })
  openPage('/?band=low&search=vhv')

  expect(await screen.findByText('No customer ID at low risk contains “vhv”.')).toBeTruthy()
  await userEvent.click(screen.getByRole('button', { name: 'Search all customers' }))

  expect(await screen.findByRole('link', { name: '7590-VHVEG' })).toBeTruthy()
  expect(calls.at(-1)).toBe('GET /customers?band=ALL&search=vhv&page=0')
})

test('Next opens the next page and stops at the last one', async () => {
  const calls = fakeBackend({
    ...loggedInAs('AGENT'),
    'GET /customers': (path: string) =>
      list([row('7590-VHVEG')], { page: Number(path.at(-1)), totalPages: 2, totalRows: 21 }),
  })
  openPage('/')

  await userEvent.click(await screen.findByRole('button', { name: 'Next' }))

  expect(await screen.findByText('21–21 of 21')).toBeTruthy()
  await userEvent.click(screen.getByRole('button', { name: 'Next' }))
  expect(calls.at(-1)).toBe('GET /customers?band=HIGH&search=&page=1')
})

test.each([
  ['ADMIN', true, true],
  ['AGENT', true, false],
  ['DEMO', false, false],
] as const)('%s sees only what the role may do', async (role, mayRescan, mayUpload) => {
  fakeBackend(loggedInAs(role))
  openPage('/')

  await screen.findByRole('table')
  expect(screen.queryByRole('button', { name: 'Re-run predictions' }) !== null).toBe(mayRescan)
  expect(screen.queryByRole('link', { name: 'Upload' }) !== null).toBe(mayUpload)
})

test('re-running the predictions says how many were scored and loads the list again', async () => {
  const calls = fakeBackend({ ...loggedInAs('AGENT'), 'POST /scan': { scored: 7043 } })
  openPage('/')

  await userEvent.click(await screen.findByRole('button', { name: 'Re-run predictions' }))

  expect(await screen.findByText('7,043 customers scored again.')).toBeTruthy()
  const after = calls.slice(calls.indexOf('POST /scan') + 1)
  expect(after.sort()).toEqual(['GET /chart', 'GET /customers?band=HIGH&search=&page=0'])
})

test('a failed re-run shows the reason from the backend and keeps the list', async () => {
  fakeBackend({ ...loggedInAs('AGENT'), 'POST /scan': new Refusal(503, 'the ML service is unreachable - is it running?') })
  openPage('/')

  await userEvent.click(await screen.findByRole('button', { name: 'Re-run predictions' }))

  expect(await screen.findByText('The ML service is unreachable - is it running?')).toBeTruthy()
  expect(screen.getByRole('table')).toBeTruthy()
})

test.each([['ADMIN', true], ['AGENT', false]] as const)(
  'without customers, %s is told what comes next', async (role, mayUpload) => {
    fakeBackend({ ...loggedInAs(role), 'GET /customers': list([]), 'GET /chart': [] })
    openPage('/')

    expect(await screen.findByRole('heading', { name: 'No customers yet' })).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Upload customers' }) !== null).toBe(mayUpload)
  })

test('says how many customers are missing because their scoring failed', async () => {
  const view = list([row('7590-VHVEG')])
  view.counts.totalCustomers = 1235
  fakeBackend({ ...loggedInAs('AGENT'), 'GET /customers': view })
  openPage('/')

  expect(await screen.findByText(/missing here: 1,234 customers\./)).toBeTruthy()
})

test('the way back from a customer leads to the same place in the list', async () => {
  fakeBackend(loggedInAs('AGENT'))
  const scrollTo = vi.fn()
  vi.stubGlobal('scrollTo', scrollTo)
  openPage('/?band=low')

  const link = await screen.findByRole('link', { name: '7590-VHVEG' })
  vi.stubGlobal('scrollY', 776)
  await userEvent.click(link)
  await screen.findByText('57.2% churn risk')
  await userEvent.click(screen.getAllByRole('link', { name: 'Customers' }).at(-1)!)
  await screen.findByRole('table')

  expect(scrollTo).toHaveBeenLastCalledWith(0, 776)
})

test('when the list cannot be loaded, "Try again" loads it', async () => {
  let broken = true
  fakeBackend({
    ...loggedInAs('AGENT'),
    'GET /customers': () => (broken ? new Refusal(500, 'Something went wrong.') : list([row('7590-VHVEG')])),
  })
  openPage('/')

  expect(await screen.findByText('Something went wrong.')).toBeTruthy()
  broken = false
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

  expect(await screen.findByRole('table')).toBeTruthy()
})
