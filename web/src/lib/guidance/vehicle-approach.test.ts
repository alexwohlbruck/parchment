import { describe, expect, test } from 'vitest'
import { buildNavRoute, pointAt } from './nav-route'
import { polyline } from '@/test/fixtures/guidance/nav-routes'
import { approachOf, closingSpeed, hasLeft, liveDepartureMs, ridePace, retimedRun, type Approach, type BoardingPath } from './vehicle-approach'
import type { VehicleCandidate } from './vehicle-switch'
import { projectLatLng } from '@/lib/geo/geodesy'

const T = Date.parse('2026-12-02T17:42:00Z')
const walk = polyline([[0, 300]])
const ride = polyline([[90, 3000]], walk.at(-1))
const route = buildNavRoute([
  { mode: 'walking', geometry: walk },
  { mode: 'transit', geometry: ride },
])
const path: BoardingPath = { route, boardS: 300, alightS: 3300, stop: ride[0] }
/** West of the stop, on the street the bus arrives by. */
const upstream = (meters: number) => ({ ...projectLatLng(ride[0], meters, 270, 1), atMs: T })
const along = (s: number) => ({ ...pointAt(route, s), atMs: T })
const PACE = 6

describe('approachOf', () => {
  test('a vehicle still coming has not passed', () => {
    const approach = approachOf(path, upstream(800), T)!
    expect(approach.passed).toBe(false)
    expect(approach.meters).toBeCloseTo(800, -1)
  })

  test('a vehicle on the ride beyond the stop has left it', () => {
    expect(approachOf(path, along(500), T)!.passed).toBe(true)
  })

  test('a vehicle at the stop has not left it', () => {
    expect(approachOf(path, along(330), T)!.passed).toBe(false)
  })

  test('far along the ride, it is taken for upstream on a loop rather than gone', () => {
    expect(approachOf(path, along(2000), T)!.passed).toBe(false)
  })

  test('an old fix says nothing', () => {
    expect(approachOf(path, upstream(800), T + 3 * 60_000)).toBeNull()
  })
})

describe('liveDepartureMs', () => {
  const coming = (meters: number): Approach => ({ meters, passed: false, atMs: T })

  test('a lapsed prediction gives way to the distance still to cover', () => {
    const departure = liveDepartureMs(coming(800), T - 60_000, PACE, T)
    expect(departure).toBeGreaterThan(T + 2 * 60_000)
  })

  test('a vehicle at the stop departs in a moment, not in the past', () => {
    expect(liveDepartureMs(coming(10), T - 5 * 60_000, PACE, T)).toBeGreaterThan(T)
  })

  test('a prediction still to come stands when the vehicle can make it', () => {
    expect(liveDepartureMs(coming(300), T + 5 * 60_000, PACE, T)).toBe(T + 5 * 60_000)
  })

  test('a prediction about to run out is pushed back when the vehicle is still too far to make it', () => {
    expect(liveDepartureMs(coming(3000), T + 60_000, PACE, T, 0)).toBeGreaterThan(T + 5 * 60_000)
  })

  test('without the vehicle measured closing in, the prediction stands', () => {
    expect(liveDepartureMs(coming(3000), T + 60_000, PACE, T)).toBe(T + 60_000)
  })

  test('a vehicle closing in faster than its timetable can make the prediction', () => {
    expect(liveDepartureMs(coming(3000), T + 4 * 60_000, PACE, T, 15)).toBe(T + 4 * 60_000)
  })

  test('a prediction still well ahead is not second-guessed', () => {
    expect(liveDepartureMs(coming(9000), T + 6 * 60_000, PACE, T, 0)).toBe(T + 6 * 60_000)
  })

  test('a vehicle past the stop left when it was seen', () => {
    expect(liveDepartureMs({ meters: 200, passed: true, atMs: T }, T + 60_000, PACE, T)).toBe(T)
  })

  test('a vehicle past the stop on an earlier trip of its block has not left on this one', () => {
    const passing: Approach = { meters: 200, passed: true, atMs: T }
    expect(hasLeft(passing, T + 11 * 60_000, T)).toBe(false)
    expect(liveDepartureMs(passing, T + 11 * 60_000, PACE, T)).toBe(T + 11 * 60_000)
  })
})

test('ridePace keeps a timetable glitch to a believable speed', () => {
  expect(ridePace(path, T, T + 500_000)).toBe(6)
  expect(ridePace(path, T, T)).toBe(20)
  expect(ridePace(path, T, T + 10_000_000)).toBe(3)
})

test('retimedRun holds later calls back by the extra wait', () => {
  const run: VehicleCandidate = { tripId: 'a', line: 'HOP', departureMs: T, calls: [{ stop: 'S1', timeMs: T + 120_000 }] }
  const later = retimedRun(run, T + 180_000)
  expect(later.departureMs).toBe(T + 180_000)
  expect(later.calls[0].timeMs).toBe(T + 300_000)
})

describe('closingSpeed', () => {
  test('how fast the vehicle has been getting nearer', () => {
    expect(closingSpeed([{ atMs: T, meters: 3000 }, { atMs: T + 30_000, meters: 2700 }, { atMs: T + 100_000, meters: 2000 }])).toBe(10)
  })

  test('too short a span says nothing', () => {
    expect(closingSpeed([{ atMs: T, meters: 3000 }, { atMs: T + 30_000, meters: 2700 }])).toBeNull()
  })

  test('a vehicle getting further away closes at zero', () => {
    expect(closingSpeed([{ atMs: T, meters: 1000 }, { atMs: T + 90_000, meters: 1500 }])).toBe(0)
  })
})
