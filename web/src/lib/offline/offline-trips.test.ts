import { describe, expect, it } from 'vitest'
import { decodeStreetGraph } from '@/lib/offline/streets/street-graph'
import { decodeTimetable, localMidnight } from '@/lib/offline/transit/timetable'
import { mapCandidate } from '@/lib/directions/trip-response'
import { planOfflineTrips, stopNodesFor } from './offline-trips'
import { T, ZONE, plus, timetablePkg } from '@/test/fixtures/offline/offline-fixtures'

describe('offline trips', () => {
  const graph = decodeStreetGraph(plus)
  // Stops a few kilometres apart, so riding beats walking.
  const timetable = decodeTimetable({
    ...timetablePkg,
    stops: timetablePkg.stops.map((s, i) => ({ ...s, lng: i * 0.05 })),
  })
  const region = { id: 'r', graph, timetable, stopNodes: stopNodesFor(graph, timetable) }

  it('plans a transit trip shaped like the online planner', () => {
    const response = planOfflineTrips([region], {
      origin: { lat: 0, lng: -0.0002 },
      destination: { lat: 0, lng: 0.1002 },
      selectedMode: 'transit',
      departAfter: (localMidnight('20261123', ZONE) + T(8, 55)) * 1000,
    })!
    const transit = response.trips.find(c => c.trip.segments.some(s => s.mode === 'transit'))!
    const ride = transit.trip.segments.find(s => s.mode === 'transit')!
    expect(ride.details!.transitDetails!.route).toMatchObject({ shortName: 'A', type: 'subway', color: '0039A6' })
    expect(ride.geometry[0]).toEqual({ lat: 0, lng: 0 })
    expect(transit.trip.segments[0].start.type).toBe('origin')
    expect(transit.trip.segments.at(-1)!.end.type).toBe('destination')
  })

  it.each(['walking', 'biking', 'transit'] as const)('leaves the heights of bridges on a %s trip to the map', selectedMode => {
    const response = planOfflineTrips([region], {
      origin: { lat: 0, lng: 0 },
      destination: selectedMode === 'transit' ? { lat: 0, lng: 0.1002 } : { lat: 0.001, lng: 0.001 },
      selectedMode,
      departAfter: (localMidnight('20261123', ZONE) + T(8, 55)) * 1000,
    })!
    expect(response.trips.length).toBeGreaterThan(0)
    for (const candidate of response.trips) {
      // An empty list would say the whole leg is on the ground, bridges included.
      expect(candidate.trip.segments.filter(s => 'structures' in s)).toEqual([])
      expect(mapCandidate(candidate, 0).segments.map(s => s.structures)).toEqual(candidate.trip.segments.map(() => undefined))
    }
  })

  it('finds nothing outside every saved area', () => {
    const far = { lat: 5, lng: 5 }
    expect(planOfflineTrips([region], { origin: far, destination: far, selectedMode: 'walking', departAfter: 0 })).toBeNull()
  })
})
