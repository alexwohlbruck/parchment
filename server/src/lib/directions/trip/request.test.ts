import { describe, test, expect } from 'bun:test'
import * as requestModule from './request'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { validateRequest } = requestModule as any

const CHARLOTTE_ORIGIN = {
  location: { lat: 35.2094, lng: -80.8605 },
  type: 'origin' as const,
  label: 'Uptown Charlotte',
}

const CHARLOTTE_DEST = {
  location: { lat: 35.2271, lng: -80.8431 },
  type: 'destination' as const,
  label: 'NoDa',
}

/** Legs stay loose so a test can swap in a bike/car access leg or move a
 *  boarding stop without restating the whole itinerary. */
type ItineraryFixture = {
  legs: Record<string, any>[]
  [key: string]: any
}

describe('validateRequest', () => {
  test('throws on fewer than 2 waypoints', () => {
    expect(() =>
      validateRequest({
        waypoints: [CHARLOTTE_ORIGIN],
      }),
    ).toThrow('at least 2 waypoints')
  })

  test('throws on empty waypoints array', () => {
    expect(() =>
      validateRequest({ waypoints: [] }),
    ).toThrow('at least 2 waypoints')
  })

  test('throws when waypoints is undefined', () => {
    expect(() =>
      validateRequest({}),
    ).toThrow('at least 2 waypoints')
  })

  test('throws when a waypoint has no location', () => {
    expect(() =>
      validateRequest({
        waypoints: [
          CHARLOTTE_ORIGIN,
          { type: 'destination', label: 'No coords' },
        ],
      }),
    ).toThrow('valid coordinates')
  })

  test('throws when lat is non-numeric', () => {
    expect(() =>
      validateRequest({
        waypoints: [
          CHARLOTTE_ORIGIN,
          { location: { lat: 'bad', lng: -80 }, type: 'destination' },
        ],
      }),
    ).toThrow('valid coordinates')
  })

  test('does not throw for valid 2-waypoint request', () => {
    expect(() =>
      validateRequest({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      }),
    ).not.toThrow()
  })

  test('does not throw for valid 3-waypoint request', () => {
    expect(() =>
      validateRequest({
        waypoints: [
          CHARLOTTE_ORIGIN,
          { location: { lat: 35.22, lng: -80.85 }, type: 'via' },
          CHARLOTTE_DEST,
        ],
      }),
    ).not.toThrow()
  })
})

// ── getTripMode ─────────────────────────────────────────────────────────────

describe('continuingLegRequest', () => {
  const { continuingLegRequest } = requestModule
  const car = { id: 'car-1', type: 'car' as const, location: { lat: 35.21, lng: -80.86 } }
  const base = {
    waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
    excludedModes: ['rideshare' as const],
    availableVehicles: [car],
  }

  test('leaves a first leg alone', () => {
    expect(continuingLegRequest(base)).toBe(base)
  })

  test('an empty-handed rider rides neither their car nor their bike', () => {
    const leg = continuingLegRequest({ ...base, heldVehicle: null })
    expect(leg.availableVehicles).toEqual([])
    expect(leg.excludedModes).toEqual(['rideshare', 'driving', 'biking'])
  })

  test('a car parked at the stop is the one driven on', () => {
    const parked = { ...car, id: 'parked', location: { lat: 35.227, lng: -80.843 } }
    const leg = continuingLegRequest({ ...base, heldVehicle: { mode: 'driving', vehicle: parked } })
    expect(leg.availableVehicles).toEqual([parked])
    expect(leg.excludedModes).toEqual(['rideshare', 'biking'])
    expect(leg.routingPreferences?.useKnownVehicleLocations).toBe(true)
  })
})

describe('modesToGenerate', () => {
  const { modesToGenerate, MAX_WALKING_TRIP_M, MAX_BIKING_TRIP_M } = requestModule

  test('a trip of any length keeps the tab modes that can make it', () => {
    expect(modesToGenerate('multi', 5_000)).toEqual(['walking', 'driving', 'biking', 'transit'])
  })

  test('a trip too long to walk drops walking from every tab', () => {
    const far = MAX_WALKING_TRIP_M + 1
    expect(modesToGenerate('driving', far)).toEqual(['driving'])
    expect(modesToGenerate('multi', far)).toEqual(['driving', 'biking', 'transit'])
    expect(modesToGenerate('walking', far)).toEqual([])
  })

  test('a trip too long to cycle drops biking too', () => {
    expect(modesToGenerate('multi', MAX_BIKING_TRIP_M + 1)).toEqual(['driving', 'transit'])
    expect(modesToGenerate('biking', MAX_BIKING_TRIP_M + 1)).toEqual([])
  })
})
