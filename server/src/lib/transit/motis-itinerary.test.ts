import { describe, test, expect } from 'bun:test'
import * as interchangeableModule from '../directions/trip/interchangeable-trips'
import * as motisModule from './motis-itinerary'
import { at, seg, ride } from '../directions/trip/trip-fixtures'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { mergeTripGroup } = interchangeableModule as any
const { buildTransitSegment, collapseWalkableTransitLegs, itineraryRideSignature, walkSecondsBudget } = motisModule as any

describe('buildTransitSegment', () => {
  const inboundLeg = {
    mode: 'BUS',
    transitLeg: true,
    from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
    to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
    startTime: '2026-01-15T08:05:00Z',
    endTime: '2026-01-15T08:25:00Z',
    duration: 1200,
    distance: 5000,
    routeShortName: '64',
    routeLongName: 'Independence Blvd',
    headsign: 'Inbound',
  }

  test('names the last stop when the headsign is only a direction', () => {
    const segment = buildTransitSegment({ ...inboundLeg, lastStopName: 'Matthews' })
    expect(segment.details.transitDetails.headsign).toBe('Matthews')
  })

  test('falls back to the route name without a last stop', () => {
    const segment = buildTransitSegment(inboundLeg)
    expect(segment.details.transitDetails.headsign).toBe('Independence Blvd')
  })

  test('builds transit segment with CO2 estimate', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
      agencyName: 'CATS',
      agencyId: 'cats',
      tripId: 'trip-1',
      routeId: 'route-9x',
    }

    const segment = buildTransitSegment(leg)

    expect(segment.co2).toBeCloseTo(5000 * 0.00005, 5) // ~50g/km
    expect('structures' in segment).toBe(false)
    const structures = [{ startDistance: 0, endDistance: 5000, kind: 'bridge', layer: 2, ways: [7], deck: 'el', source: 'estimated', profile: [[0, 29, 9], [5000, 29, 9]] }]
    expect(buildTransitSegment({ ...leg, structures }).structures).toEqual(structures)
    expect(segment.mode).toBe('transit')
  })

  test('includes realtime data when leg has realTime flag', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
      realTime: true,
      departureDelay: 120, // 2 minutes late
    }

    const segment = buildTransitSegment(leg)

    expect(segment.details.transitDetails.realTimeData).toBe(true)
    expect(segment.details.transitDetails.delay).toBe(120)
  })

  test('omits realtime fields when leg is not realtime', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
    }

    const segment = buildTransitSegment(leg)

    expect(segment.details.transitDetails.realTimeData).toBeUndefined()
    expect(segment.details.transitDetails.delay).toBeUndefined()
  })

  test('exposes barrelman interchangeable routes as routeOptions', () => {
    const leg = {
      mode: 'SUBWAY',
      transitLeg: true,
      from: { name: '14 St-Union Sq', lat: 40.73, lng: -73.99, stopId: '5_R20' },
      to: { name: '96 St', lat: 40.79, lng: -73.97, stopId: '5_R30' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: 'Q',
      routeId: 'Q',
      routeColor: 'FCCC0A',
      headsign: '96 St',
      // Barrelman attached every line that runs this segment directly, even
      // though MOTIS's time-optimal search only returned the Q.
      interchangeableRoutes: [
        { routeId: 'Q', shortName: 'Q', color: 'FCCC0A' },
        { routeId: 'N', shortName: 'N', color: 'FCCC0A' },
      ],
    }

    const segment = buildTransitSegment(leg)

    const opts = segment.details.transitDetails.routeOptions
    expect(opts).toBeDefined()
    expect(opts.map((o: { shortName?: string }) => o.shortName)).toEqual(['N', 'Q'])
  })

  test('omits routeOptions when the only direct line is the leg itself', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      routeId: 'r9x',
      interchangeableRoutes: [{ routeId: 'r9x', shortName: '9X' }],
    }

    const segment = buildTransitSegment(leg)

    expect(segment.details.transitDetails.routeOptions).toBeUndefined()
  })

  test('mergeTripGroup dedupes routeOptions by shortName across raw/prefixed ids', () => {
    // The GTFS-derived set carries raw route ids ("2"); a MOTIS leg's route id
    // is feed-prefixed ("5_2"). Keying the union by id would list each line
    // twice — dedupe by shortName instead.
    const mk = (start: string, routeId: string, shortName: string) => ({
      earliestStartTime: start,
      latestEndTime: start,
      tripStats: { totalDuration: 600 },
      segments: [
        {
          mode: 'transit',
          details: {
            transitDetails: {
              route: { id: routeId, shortName },
              routeOptions: [
                { id: '2', shortName: '2' },
                { id: '3', shortName: '3' },
              ],
            },
          },
        },
      ],
    })
    const group = [
      mk('2026-01-15T08:00:00Z', '5_2', '2'),
      mk('2026-01-15T08:03:00Z', '5_3', '3'),
    ]

    const merged = mergeTripGroup(group)
    const opts = merged.segments[0].details.transitDetails.routeOptions

    expect(opts.map((o: { shortName?: string }) => o.shortName)).toEqual(['2', '3'])
  })

  describe('mergeTripGroup survivor', () => {
    // Same stops, different departures: the 4 leaves first but is slower.
    const departure = (route: string, start: string, end: string, duration: number) => ({
      earliestStartTime: start,
      latestEndTime: end,
      tripStats: { totalDuration: duration },
      segments: [{
        mode: 'transit',
        endTime: end,
        details: { transitDetails: { route: { id: route, shortName: route } } },
      }],
    })
    const early = departure('4', '2026-01-15T08:00:00Z', '2026-01-15T08:30:00Z', 1800)
    const late = departure('5', '2026-01-15T08:05:00Z', '2026-01-15T08:25:00Z', 1200)
    const merge = (group: unknown[], sort?: string, arriveBy = false) =>
      mergeTripGroup(group, sort, arriveBy)

    test('depart-at keeps the earliest arrival, not the first to leave', () => {
      expect(merge([early, late]).earliestStartTime).toBe(late.earliestStartTime)
    })

    test('depart-at breaks an arrival tie on the shorter ride', () => {
      const slow = departure('4', '2026-01-15T08:00:00Z', '2026-01-15T08:25:00Z', 1500)
      expect(merge([slow, late]).tripStats.totalDuration).toBe(1200)
    })

    test('arrive-by keeps the latest departure', () => {
      const lastOut = departure('5', '2026-01-15T08:10:00Z', '2026-01-15T08:29:00Z', 1140)
      expect(merge([late, lastOut, early], undefined, true).earliestStartTime)
        .toBe(lastOut.earliestStartTime)
    })

    test('a named sort decides before arrive-by does', () => {
      const slowLast = departure('5', '2026-01-15T08:10:00Z', '2026-01-15T08:45:00Z', 2100)
      expect(merge([slowLast, early], undefined, true)).toBe(slowLast)
      expect(merge([slowLast, early], 'shortest', true)).toBe(early)
    })
  })

  test('realtime without delay only sets realTimeData flag', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
      realTime: true,
      // no departureDelay field
    }

    const segment = buildTransitSegment(leg)

    expect(segment.details.transitDetails.realTimeData).toBe(true)
    expect(segment.details.transitDetails.delay).toBeUndefined()
  })

  test('converts GeoJSON geometry to lat/lng array', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
      geometry: {
        type: 'LineString',
        coordinates: [[-80.85, 35.21], [-80.845, 35.215], [-80.84, 35.22]],
      },
    }

    const segment = buildTransitSegment(leg)

    expect(segment.geometry).toHaveLength(3)
    expect(segment.geometry[0]).toEqual({ lat: 35.21, lng: -80.85 })
    expect(segment.geometry[2]).toEqual({ lat: 35.22, lng: -80.84 })
  })

  test('computes distance from geometry when leg distance is 0', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 0, // MOTIS sometimes returns 0
      routeShortName: '9X',
      headsign: 'Downtown',
      geometry: {
        type: 'LineString',
        coordinates: [[-80.85, 35.21], [-80.84, 35.22]],
      },
    }

    const segment = buildTransitSegment(leg)

    // Should compute a non-zero distance from the geometry
    expect(segment.distance).toBeGreaterThan(0)
  })

  test('maps intermediate stops from leg', () => {
    const leg = {
      mode: 'BUS',
      transitLeg: true,
      from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
      to: { name: 'Stop C', lat: 35.23, lng: -80.83, stopId: 'sc' },
      startTime: '2026-01-15T08:05:00Z',
      endTime: '2026-01-15T08:25:00Z',
      duration: 1200,
      distance: 5000,
      routeShortName: '9X',
      headsign: 'Downtown',
      intermediateStops: [
        { name: 'Stop B', lat: 35.22, lng: -80.84, stopId: 'sb', arrival: '2026-01-15T08:15:00Z', departure: '2026-01-15T08:15:30Z' },
      ],
    }

    const segment = buildTransitSegment(leg)

    // stops = [departure, ...intermediate, arrival]
    const stops = segment.details.transitDetails.stops
    expect(stops).toHaveLength(3)
    expect(stops[0].name).toBe('Stop A')
    expect(stops[1].name).toBe('Stop B')
    expect(stops[1].stopSequence).toBe(1)
    expect(stops[2].name).toBe('Stop C')
  })
})

test('itineraryRideSignature tells two departures of one routing apart', () => {
  const leg = (tripId: string) => ({
    mode: 'SUBWAY', transitLeg: true, routeId: 'A', tripId, from: { stopId: 's1' }, to: { stopId: 's2' },
  })
  const walk = { mode: 'WALK', from: {}, to: {} }
  expect(itineraryRideSignature({ legs: [walk, leg('t1'), walk] })).toBe('A@t1:s1→s2')
  expect(itineraryRideSignature({ legs: [leg('t1')] })).not.toBe(
    itineraryRideSignature({ legs: [leg('t2')] }),
  )
  expect(itineraryRideSignature({ legs: [{ mode: 'BIKE', from: {}, to: {} }] })).toBe('BIKE:→')
})

test('walkSecondsBudget converts a distance with headroom and respects the floor', () => {
  expect(walkSecondsBudget(1000, 600)).toBe(917)
  expect(walkSecondsBudget(undefined, 600)).toBe(600)
  expect(walkSecondsBudget(1000, 600, 1500)).toBe(1500)
})

test('collapseWalkableTransitLegs walks a short hop and merges it into the walk beside it', () => {
  const hop = ride(['a', 'b'], 'B1', {
    start: at(40.01, -74), end: at(40.012, -74), duration: 120, distance: 250,
    startTime: '2026-01-01T10:10:00.000Z', endTime: '2026-01-01T10:12:00.000Z',
  })
  const out = collapseWalkableTransitLegs([seg('walking'), hop] as any)
  expect(out).toHaveLength(1)
  expect(out[0].mode).toBe('walking')
  expect(out[0].end).toEqual(at(40.012, -74))
  expect(out[0].duration).toBe(720)

  const longRide = ride(['a', 'b'], '2', { duration: 900 })
  const farRide = ride(['a', 'b'], '2', { duration: 120, end: at(40.1, -74) })
  expect(collapseWalkableTransitLegs([longRide, farRide] as any).map((s: any) => s.mode)).toEqual(['transit', 'transit'])
})
