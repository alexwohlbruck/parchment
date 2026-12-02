import { describe, expect, test } from 'vitest'
import { projectLatLng } from '@/lib/map/movement-interpolation'
import { buildNavRoute, pointAt } from './nav-route'
import { polyline } from './test-routes'
import { approachOf, liveDepartureMs, ridePace, retimedRun, type Approach, type BoardingPath } from './vehicle-approach'
import type { VehicleCandidate } from './vehicle-switch'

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

  test('a prediction sooner than the vehicle could get there is pushed back', () => {
    expect(liveDepartureMs(coming(3000), T + 60_000, PACE, T)).toBeGreaterThan(T + 5 * 60_000)
  })

  test('a vehicle past the stop left when it was seen', () => {
    expect(liveDepartureMs({ meters: 200, passed: true, atMs: T }, T + 60_000, PACE, T)).toBe(T)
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
