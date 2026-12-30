import { describe, expect, it } from 'vitest'
import { boxFillsView, tripsBounds } from './trip-bounds'
import type { TripsResponse } from '@/types/directions.types'

const trips = {
  trips: [
    { id: 'a', segments: [{ geometry: [{ lat: 35.2, lng: -80.8 }, { lat: 35.3, lng: -80.7 }] }] },
    { id: 'b', segments: [{ geometry: [{ lat: 36, lng: -79 }] }] },
  ],
  request: { waypoints: [{ coordinate: { lat: 35.19, lng: -80.85 } }] },
} as unknown as TripsResponse

describe('tripsBounds', () => {
  it('covers only the visible trips and the waypoints', () => {
    expect(tripsBounds(trips, new Set(['a']))).toEqual({
      minLat: 35.19, minLng: -80.85, maxLat: 35.3, maxLng: -80.7,
    })
  })

  it('returns null when no trip is visible', () => {
    expect(tripsBounds(trips, new Set())).toBeNull()
  })
})

describe('boxFillsView', () => {
  const view = { x: 0, y: 0, width: 1000, height: 800 }

  it('leaves a trip that already fills the view where it is', () => {
    expect(boxFillsView({ x: 100, y: 100, width: 600, height: 300 }, view)).toBe(true)
  })

  it('refits a trip that runs past the top, as one beyond a pitched horizon does', () => {
    expect(boxFillsView({ x: 100, y: -50, width: 600, height: 300 }, view)).toBe(false)
  })

  it('refits a trip too small to read at this zoom', () => {
    expect(boxFillsView({ x: 100, y: 100, width: 200, height: 100 }, view)).toBe(false)
  })

  it('refits a trip under the side panel', () => {
    expect(boxFillsView({ x: 100, y: 100, width: 600, height: 300 }, { x: 400, y: 0, width: 1200, height: 800 })).toBe(false)
  })
})
