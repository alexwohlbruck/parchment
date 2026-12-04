import { describe, expect, test } from 'vitest'
import { LngLat } from 'maplibre-gl'
import type { Waypoint } from '@/types/map.types'
import { isCoordinateLabel, waypointLabel } from '@/lib/directions/waypoint-label'
import { currentLocationWaypoint } from '@/lib/directions/current-location'

describe('waypointLabel', () => {
  test('uses the place name, then coordinates, then nothing', () => {
    const lngLat = new LngLat(-74.123456789, 40.7)
    expect(waypointLabel({ lngLat, place: { id: 'p', name: { value: 'Cafe' } } } as unknown as Waypoint)).toBe('Cafe')
    expect(waypointLabel({ lngLat, place: null } as Waypoint)).toBe('40.70000, -74.12346')
    expect(waypointLabel({ lngLat: null } as unknown as Waypoint)).toBe('')
  })

  test('leaves the field empty for the current location', () => {
    expect(waypointLabel(currentLocationWaypoint(1, 2))).toBe('')
  })

  test('its coordinate fallback is recognised as one', () => {
    expect(isCoordinateLabel(waypointLabel({ lngLat: new LngLat(-74.1, 40.7), place: null } as Waypoint))).toBe(true)
    expect(isCoordinateLabel('12 Main St')).toBe(false)
  })
})
