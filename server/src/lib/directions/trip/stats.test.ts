import { describe, test, expect } from 'bun:test'
import * as statsModule from './stats'
import { trip } from './trip-fixtures'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { sumLegFares } = statsModule as any

test('sumLegFares adds one currency and gives up on a mix', () => {
  const fare = (value: number, currency: string) => trip([], { tripStats: { totalCost: { value, currency } } })
  expect(sumLegFares([fare(2, 'USD'), trip([]), fare(3, 'USD')])).toEqual({ value: 5, currency: 'USD' })
  expect(sumLegFares([fare(2, 'USD'), fare(3, 'EUR')])).toBeNull()
  expect(sumLegFares([trip([])])).toBeNull()
})
