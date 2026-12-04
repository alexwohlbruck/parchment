import { describe, test, expect } from 'bun:test'
import * as interchangeableModule from './interchangeable-trips'
import { seg, trip, ride } from './trip-fixtures'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { betterDeparture, tripMergeSignature } = interchangeableModule as any

test('tripMergeSignature ignores the route but not the stops or the street legs', () => {
  const sig = (segments: any[]) => tripMergeSignature(trip(segments))
  expect(sig([seg('walking'), ride(['a', 'b'], '4')])).toBe(sig([seg('walking'), ride(['a', 'b'], '5')]))
  expect(sig([ride(['a', 'b'], '4')])).not.toBe(sig([ride(['a', 'c'], '4')]))
  expect(sig([seg('walking')])).not.toBe(sig([seg('walking', { distance: 1200 })]))
  expect(sig([seg('walking')])).toBe('walking:40.0000,-74.0000>40.0100,-74.0000:1000')
})

test('betterDeparture follows the sort, then the deadline or arrival, then the shorter ride', () => {
  const early = trip([seg('walking')], { earliestStartTime: '2026-01-01T10:00:00Z', latestEndTime: '2026-01-01T10:30:00Z' })
  const late = trip([seg('walking')], { earliestStartTime: '2026-01-01T10:10:00Z', latestEndTime: '2026-01-01T10:40:00Z' })
  expect(betterDeparture(early, late, undefined, false)).toBe(early)
  expect(betterDeparture(early, late, undefined, true)).toBe(late)
  const cheapLate = { ...late, tripStats: { ...late.tripStats, totalCost: { value: 1, currency: 'USD' } } }
  const dearEarly = { ...early, tripStats: { ...early.tripStats, totalCost: { value: 5, currency: 'USD' } } }
  expect(betterDeparture(dearEarly, cheapLate, 'cheapest', false)).toBe(cheapLate)
  const shorter = { ...early, tripStats: { ...early.tripStats, totalDuration: 300 } }
  expect(betterDeparture(early, shorter, undefined, false)).toBe(shorter)
  expect(betterDeparture(early, { ...early }, undefined, false)).toBe(early)
})
