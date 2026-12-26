import { expect, test } from 'vitest'
import { bandOf, toPercentStep } from '../bands'
import { money, percent, plural, whole } from '../format'

test('numbers are written for people', () => {
  expect(whole(77175.79)).toBe('77,176')
  expect(money(1234.5)).toBe('1,234.50')
  expect(percent(0.865)).toBe('86.5%')
  expect(plural(1, 'month')).toBe('1 month')
  expect(plural(7043, 'customer')).toBe('7,043 customers')
})

test('a customer belongs to the bar the database counts them in', () => {
  // computers store 0.57 and 0.29 as slightly less, which must not move them one bar to the left
  expect(toPercentStep(0.57)).toBe(57)
  expect(toPercentStep(0.29)).toBe(29)
  expect(toPercentStep(0.5399)).toBe(53)
  expect(toPercentStep(1)).toBe(99)
})

test('the limits belong to the band above', () => {
  expect([12, 13, 52, 53].map(bandOf)).toEqual(['LOW', 'MEDIUM', 'MEDIUM', 'HIGH'])
})
