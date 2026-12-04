import { describe, expect, test } from 'vitest'
import { LngLat } from 'maplibre-gl'
import type { Waypoint } from '@/types/map.types'
import { locatedVehicles, tripRequest, tripRequestKey } from '@/lib/directions/trip-request'
import { currentLocationWaypoint } from '@/lib/directions/current-location'

const at = (lat: number, lng: number): Waypoint =>
  ({ lngLat: new LngLat(lng, lat), place: null }) as Waypoint

const inputs = {
  selectedMode: 'multi',
  sort: 'balanced',
  excludedModes: ['ferry'],
  availableVehicles: [],
  routingPreferences: { avoidHills: true },
  departureTime: null,
  originMotion: { heading: 90, speed: 3 },
  requestId: 'r1',
}

describe('tripRequestKey', () => {
  test('changes with any input that changes the plan and skips unplaced stops', () => {
    const key = (over = {}) =>
      tripRequestKey([at(1, 2), { lngLat: null } as Waypoint, at(3, 4)], {
        mode: 'multi',
        sort: 'balanced',
        excludedModes: ['ferry', 'bus'],
        departureTime: null,
        preferences: { a: 1 },
        ...over,
      })
    expect(key()).toBe('1,2;3,4|multi|balanced|ferry,bus||{"a":1}')
    expect(key({ departureTime: 'T' })).toBe('1,2;3,4|multi|balanced|ferry,bus|T|{"a":1}')
    expect(key({ sort: 'fastest' })).not.toBe(key())
  })
})

describe('tripRequest', () => {
  test('labels ends and vias, and leaves default sort and leave-now unsaid', () => {
    const request = tripRequest([at(1, 2), at(3, 4), at(5, 6)], inputs)
    expect(request.waypoints.map(w => w.type)).toEqual(['origin', 'via', 'destination'])
    expect(request).not.toHaveProperty('sortPreference')
    expect(request).not.toHaveProperty('preferredDepartureTime')
    expect(request.waypoints[0]).not.toHaveProperty('heading')
  })

  test('sends motion only for a trip that starts at the current location', () => {
    const request = tripRequest([currentLocationWaypoint(1, 2), currentLocationWaypoint(3, 4)], {
      ...inputs,
      sort: 'fastest',
      departureTime: 'T',
    })
    expect(request.waypoints[0]).toMatchObject({ heading: 90, speed: 3, label: 'Current location' })
    expect(request.waypoints[1]).not.toHaveProperty('heading')
    expect(request.sortPreference).toBe('fastest')
    expect(request.preferredDepartureTime).toBe('T')
  })
})

describe('locatedVehicles', () => {
  test('keeps only vehicles with a known position', () => {
    expect(
      locatedVehicles([
        { id: 'a', type: 'car', energyType: null, name: null, lastKnownLocation: { lat: 1, lng: 2 } },
        { id: 'b', type: 'bike', lastKnownLocation: null },
      ]),
    ).toEqual([{ id: 'a', type: 'car', energyType: undefined, name: undefined, location: { lat: 1, lng: 2 } }])
  })
})
