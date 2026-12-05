import { describe, expect, test } from 'vitest'
import { adoptItinerary, alightEarly, parkAndWalk, puckOrigin, rerouteOrigin, spliceReroute, splitAtStop } from './reroute'
import type { NavSegmentInput } from './nav-route'
import { distanceMeters } from '@/lib/geo/geodesy'

describe('rerouteOrigin', () => {
  test('leads the traveller by a few seconds of travel', () => {
    const at = { lat: 40.7, lng: -73.99 }
    expect(distanceMeters(at, rerouteOrigin(at, 90, 10))).toBeCloseTo(80, 0)
  })

  test('stays put when stopped or heading is unknown', () => {
    const at = { lat: 40.7, lng: -73.99 }
    expect(rerouteOrigin(at, null, 10)).toEqual(at)
    expect(rerouteOrigin(at, 90, 0.2)).toEqual(at)
  })
})

describe('puckOrigin', () => {
  test('plans from ahead of the puck, carrying its heading and speed', () => {
    const at = { lat: 40.7, lng: -73.99 }
    const origin = puckOrigin({ position: at, bearing: 90, speed: 10 })
    expect(origin.position).toEqual(rerouteOrigin(at, 90, 10))
    expect(origin).toMatchObject({ heading: 90, speed: 10 })
  })
})

describe('spliceReroute', () => {
  const leg: NavSegmentInput[] = [
    { mode: 'walking', geometry: [] },
    { mode: 'driving', geometry: [] },
    { mode: 'walking', geometry: [] },
  ]

  test('replaces the current segment and keeps those after it', () => {
    const fresh = { geometry: [{ lat: 1, lng: 1 }] }
    const result = spliceReroute(leg, 1, fresh)
    expect(result.map(s => s.mode)).toEqual(['driving', 'walking'])
    expect(result[0].geometry).toEqual(fresh.geometry)
  })

  test('drops the lanes drawn from the replaced geometry', () => {
    const laned: NavSegmentInput[] = [{ mode: 'driving', geometry: [], laneGeometry: { coordinates: [], measures: [] }, lanePlan: [] }]
    const result = spliceReroute(laned, 0, { geometry: [{ lat: 1, lng: 1 }] })
    expect(result[0].laneGeometry).toBeUndefined()
    expect(result[0].lanePlan).toBeUndefined()
  })
})

describe('splitAtStop', () => {
  const segments: (NavSegmentInput & { end?: { label?: string } })[] = [
    { mode: 'driving', end: { label: 'Home' } },
    { mode: 'walking', end: { label: 'Door' } },
  ]
  const stop = { label: 'Cafe', location: { lat: 1, lng: 2 } }

  test('ends this leg at the stop and carries the rest on', () => {
    const split = splitAtStop(segments, 0, { geometry: [] }, { geometry: [stop.location] }, stop)
    expect(split?.leg).toEqual([{ mode: 'driving', geometry: [], end: { label: 'Cafe', location: stop.location } }])
    expect(split?.continuation).toEqual([
      { mode: 'driving', end: { label: 'Home' }, geometry: [stop.location] },
      { mode: 'walking', end: { label: 'Door' } },
    ])
  })
})

describe('adoptItinerary', () => {
  test('takes the leg index of the segment replaced and ends where the leg did', () => {
    const line = [{ lat: 0, lng: 0 }, { lat: 0, lng: 1 }]
    type Seg = { mode: string; geometry: typeof line; legIndex: number; end?: { label: string } }
    const old: Seg[] = [
      { mode: 'walking', geometry: line, legIndex: 2 },
      { mode: 'transit', geometry: line, legIndex: 2, end: { label: 'Home' } },
    ]
    const fresh: Seg[] = [{ mode: 'walking', geometry: line, legIndex: 0 }, { mode: 'transit', geometry: line, legIndex: 0 }]
    const leg = adoptItinerary(old, 0, fresh)
    expect(leg.map(s => s.legIndex)).toEqual([2, 2])
    expect(leg[1].end).toEqual({ label: 'Home' })
    expect(leg[0].end).toBeUndefined()
  })
})

describe('parkAndWalk', () => {
  const door = { label: 'Bakery', location: { lat: 2, lng: 2 } }
  const lot = { label: 'Deck', location: { lat: 1, lng: 1 } }
  const toLot = { geometry: [{ lat: 0, lng: 0 }, lot.location] }
  const walk = { mode: 'walking', geometry: [lot.location, door.location] }
  type Seg = NavSegmentInput & { legIndex?: number; end?: { label?: string; location?: { lat: number; lng: number } } }

  test('ends a drive to the door at the lot and walks on to the door', () => {
    const leg: Seg[] = [{ mode: 'driving', geometry: [], legIndex: 1, end: door }]
    const result = parkAndWalk(leg, 0, toLot, walk, lot)
    expect(result.map(s => s.mode)).toEqual(['driving', 'walking'])
    expect(result[0].end).toEqual(lot)
    expect(result[1]).toMatchObject({ legIndex: 1, end: door, geometry: walk.geometry })
  })

  test('replaces the walk from a lot the leg already parks at', () => {
    const leg: Seg[] = [
      { mode: 'driving', geometry: [], end: { label: 'Far lot' } },
      { mode: 'walking', geometry: [], end: door },
      { mode: 'transit', geometry: [] },
    ]
    const result = parkAndWalk(leg, 0, toLot, walk, lot)
    expect(result.map(s => s.mode)).toEqual(['driving', 'walking', 'transit'])
    expect(result[1].end).toEqual(door)
  })

  test('does not carry the drive onto the walk', () => {
    const leg: Seg[] = [{ mode: 'driving', geometry: [], drivingSide: 'left', end: door }]
    expect(parkAndWalk(leg, 0, toLot, walk, lot)[1].drivingSide).toBeUndefined()
  })
})

describe('alightEarly', () => {
  const door = { label: 'Home', location: { lat: 2, lng: 2 } }
  type Seg = NavSegmentInput & { startTime?: Date; endTime?: Date; end?: typeof door; lineName?: string }
  const leg: Seg[] = [
    { mode: 'walking', geometry: [] },
    { mode: 'transit', geometry: [], lineName: '4' },
    { mode: 'walking', geometry: [], duration: 120, end: door },
  ]

  test('swaps in the shorter ride and the walk from its stop, timed from when it gets in', () => {
    const ride: Seg = { mode: 'transit', geometry: [], lineName: '2', endTime: new Date(60_000) }
    const result = alightEarly(leg, 1, ride, { geometry: [{ lat: 1, lng: 1 }, door.location], duration: 420 })!
    expect(result.map(s => s.lineName ?? s.mode)).toEqual(['walking', '2', 'walking'])
    expect(result[2]).toMatchObject({ mode: 'walking', duration: 420, end: door, endTime: new Date(480_000) })
  })

  test('only when a walk to the end follows the ride', () => {
    expect(alightEarly(leg.slice(0, 2), 1, leg[1], {})).toBeNull()
    expect(alightEarly([...leg, leg[1]], 1, leg[1], {})).toBeNull()
  })
})
