import { describe, expect, it } from 'vitest'
import { decodeStreetGraph } from '@/lib/offline/streets/street-graph'
import { decodeTimetable, localMidnight } from '@/lib/offline/transit/timetable'
import { planOfflineTrips, stopNodesFor } from './offline-trips'
import { T, ZONE, plus, timetablePkg, streets, BOTH } from '@/test/fixtures/offline/offline-fixtures'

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

  it('finds nothing outside every saved area', () => {
    const far = { lat: 5, lng: 5 }
    expect(planOfflineTrips([region], { origin: far, destination: far, selectedMode: 'walking', departAfter: 0 })).toBeNull()
  })
})

describe('offline street elevations', () => {
  const pkg = streets([[0, 0], [0.001, 0], [0.002, 0]], [[0, 1, BOTH], [1, 2, BOTH]])
  const route = (reverse: boolean, structures?: typeof pkg.structures) => {
    const graph = decodeStreetGraph({ ...pkg, structures })
    const a = { lat: 0, lng: -0.0001 }
    const b = { lat: 0, lng: 0.0021 }
    return planOfflineTrips([{ id: 'area', graph }], {
      origin: reverse ? b : a, destination: reverse ? a : b, selectedMode: 'walking', departAfter: 0,
    })!.trips[0].trip.segments[0]
  }

  it('keeps unknown coverage distinct from a known ground-only route', () => {
    expect(route(false).structures).toBeUndefined()
    expect(route(false, []).structures).toEqual([])
  })

  it('joins full edges when coordinate rounding puts a tiny gap between profiles', () => {
    const parts = [0, 1].map(edge => ({
      edge, kind: 'bridge' as const, ways: [77], startDistance: 0, endDistance: 111.1,
      profile: [[0, 20, 5], [111.1, 20, 5]] as [number, number, number][],
    }))
    for (const reverse of [false, true]) {
      const [first, second] = route(reverse, parts).structures!
      expect(first.endDistance).toBe(second.startDistance)
      expect(first.profile!.at(-1)![0]).toBe(second.profile![0][0])
    }
  })

  it('accounts for snap and preceding edges and reverses the profile without mutating the package', () => {
    const structures: NonNullable<typeof pkg.structures> = [
      { edge: 1, kind: 'bridge', ways: [77], startDistance: 5, endDistance: 45, profile: [[5, 22, 3], [45, 24, 5]] },
      { edge: 1, kind: 'tunnel', ways: [78], startDistance: 50, endDistance: 82 },
    ]
    const forward = route(false, structures).structures!
    expect(forward[0].startDistance).toBeCloseTo(127.3, 1)
    const reverse = route(true, structures).structures!
    expect(reverse.map(s => s.kind)).toEqual(['tunnel', 'bridge'])
    expect(reverse[1].startDistance).toBeCloseTo(77.3, 1)
    expect(reverse[1].profile).toEqual([[reverse[1].startDistance, 24, 5], [reverse[1].endDistance, 22, 3]])
    expect(structures[0].profile![0]).toEqual([5, 22, 3])
  })
})
