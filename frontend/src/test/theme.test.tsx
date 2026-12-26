import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, test } from 'vitest'
import { fakeBackend, loggedInAs, openPage } from './backend'

test('the theme button switches the colours and remembers the choice', async () => {
  fakeBackend(loggedInAs('DEMO'))
  openPage('/')

  await userEvent.click(await screen.findByRole('button', { name: 'Use light theme' }))
  expect(document.documentElement.dataset.theme).toBe('light')
  expect(localStorage.getItem('theme')).toBe('light')

  await userEvent.click(screen.getByRole('button', { name: 'Use dark theme' }))
  expect(document.documentElement.dataset.theme).toBe('dark')
})
