import { describe, test, expect, mock, beforeEach, spyOn } from 'bun:test'
import * as statsModule from '../../lib/directions/trip/stats'
import * as waypointTimingModule from '../../lib/directions/trip/waypoint-timing'
import * as scoringModule from '../../lib/directions/trip/scoring'
import * as rankingModule from '../../lib/directions/trip/ranking'
import { modesToGenerate } from '../../lib/directions/trip/request'
import * as arrivalPointsModule from '../place/arrival-points.service'
import type { MultimodalTripResponse } from '../../types/trip.types'
import { metersBetween } from '../../lib/geo/distance'

// ── Mock dependencies before imports ─────────────────────────────────────────

/** Mocks are re-implemented per test with varied response shapes, which the
 *  shape inferred from the initial implementation would reject. */
type AnyAsync = (...args: any[]) => Promise<any>

// Mock routing service — used for walking/biking/driving segments
const mockGetRoute = mock<AnyAsync>(async () => ({
  routes: [
    {
      distance: 500,
      duration: 360,
      legs: [
        {
          distance: 500,
          duration: 360,
          geometry: {
            type: 'LineString' as const,
            coordinates: [
              [-80.8, 35.2],
              [-80.81, 35.21],
            ],
          },
          instructions: [],
          totalElevationGain: 10,
          totalElevationLoss: 5,
          maxElevation: 250,
          minElevation: 240,
          edgeSegments: [],
        },
      ],
    },
  ],
}))

mock.module('./routing.service', () => ({
  routingService: { getRoute: mockGetRoute },
}))

// Mock transit routing service — used for transit legs
const mockGetIntermodalRoute = mock<AnyAsync>(async () => ({
  itineraries: [],
  metadata: { searchWindow: 3600 },
}))
const mockGetNearestEntrance = mock<AnyAsync>(async () => null)
const mockFindEntrances = mock<AnyAsync>(async () => null)
const mockGetRoutesForStop = mock<AnyAsync>(async () => [])
const mockGetStopDepartures = mock<AnyAsync>(async () => null)

mock.module('./transit-routing.service', () => ({
  transitRoutingService: {
    getIntermodalRoute: mockGetIntermodalRoute,
    getNearestEntrance: mockGetNearestEntrance,
    findEntrances: mockFindEntrances,
    getRoutesForStop: mockGetRoutesForStop,
    getStopDepartures: mockGetStopDepartures,
  },
}))

// Mock search service — used for parking lookup
const mockSearchByCategory = mock<AnyAsync>(async () => [])

mock.module('../search/search.service', () => ({
  searchByCategory: mockSearchByCategory,
}))

const mockForwardGeocode = mock<AnyAsync>(async () => ({ results: [], integrationId: null }))

mock.module('../search/geocoding.service', () => ({
  forwardGeocode: mockForwardGeocode,
}))

// ── Import under test (after mocks) ──────────────────────────────────────────

const { TripService } = await import('./trip.service')

// Fixtures are partial trips and legs, so the pure helpers are called untyped.
const { applyWaypointTimeConstraints } = waypointTimingModule as any
const { calculateStats } = statsModule as any
const { computeOverallScore, scoreComfort, scoreCost, scoreEnvironmental, scoreSafety, scoreTime } = scoringModule as any
const { rankByMetric } = rankingModule as any

// ── Test fixtures ────────────────────────────────────────────────────────────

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

function makeTransitItinerary(overrides: Record<string, any> = {}): ItineraryFixture {
  return {
    duration: 1800,
    startTime: '2026-01-15T08:00:00Z',
    endTime: '2026-01-15T08:30:00Z',
    walkTime: 600,
    transitTime: 1200,
    waitingTime: 0,
    walkDistance: 500,
    transfers: 0,
    legs: [
      {
        mode: 'WALK',
        transitLeg: false,
        from: { name: 'Origin', lat: 35.2094, lng: -80.8605 },
        to: {
          name: 'Stop A',
          lat: 35.21,
          lng: -80.85,
          stopId: 'stop-a',
        },
        startTime: '2026-01-15T08:00:00Z',
        endTime: '2026-01-15T08:05:00Z',
        duration: 300,
        distance: 250,
      },
      {
        mode: 'BUS',
        transitLeg: true,
        from: {
          name: 'Stop A',
          lat: 35.21,
          lng: -80.85,
          stopId: 'stop-a',
        },
        to: {
          name: 'Stop B',
          lat: 35.225,
          lng: -80.845,
          stopId: 'stop-b',
        },
        startTime: '2026-01-15T08:05:00Z',
        endTime: '2026-01-15T08:25:00Z',
        duration: 1200,
        distance: 5000,
        routeShortName: '9X',
        routeLongName: 'Express Downtown',
        routeColor: '0000FF',
        routeTextColor: 'FFFFFF',
        headsign: 'NoDa',
        agencyName: 'Charlotte CATS',
        agencyId: 'cats-agency',
        tripId: 'trip-123',
        routeId: 'route-9x',
        geometry: {
          type: 'LineString',
          coordinates: [
            [-80.85, 35.21],
            [-80.845, 35.225],
          ],
        },
        intermediateStops: [
          {
            name: 'Mid Stop',
            lat: 35.218,
            lng: -80.848,
            stopId: 'mid-stop',
            arrival: '2026-01-15T08:15:00Z',
            departure: '2026-01-15T08:15:30Z',
          },
        ],
      },
      {
        mode: 'WALK',
        transitLeg: false,
        from: {
          name: 'Stop B',
          lat: 35.225,
          lng: -80.845,
          stopId: 'stop-b',
        },
        to: { name: 'Destination', lat: 35.2271, lng: -80.8431 },
        startTime: '2026-01-15T08:25:00Z',
        endTime: '2026-01-15T08:30:00Z',
        duration: 300,
        distance: 250,
      },
    ],
    ...overrides,
  }
}

function makeBasicWalkRoute(distance: number, duration: number) {
  return {
    routes: [
      {
        distance,
        duration,
        legs: [
          {
            distance,
            duration,
            geometry: {
              type: 'LineString' as const,
              coordinates: [
                [-80.8, 35.2],
                [-80.81, 35.21],
              ],
            },
            instructions: [{ text: 'Walk north' }],
            totalElevationGain: 5,
            totalElevationLoss: 3,
            maxElevation: 248,
            minElevation: 243,
            edgeSegments: [],
          },
        ],
      },
    ],
  }
}

// ── Setup ────────────────────────────────────────────────────────────────────

let tripService: InstanceType<typeof TripService>

beforeEach(() => {
  mockGetRoute.mockReset()
  mockGetIntermodalRoute.mockReset()
  mockGetNearestEntrance.mockReset()
  mockGetNearestEntrance.mockImplementation(async () => null)
  mockSearchByCategory.mockReset()
  mockGetRoutesForStop.mockReset()
  mockGetRoutesForStop.mockImplementation(async () => [])
  mockGetStopDepartures.mockReset()
  mockGetStopDepartures.mockImplementation(async () => null)
  mockForwardGeocode.mockReset()
  mockForwardGeocode.mockImplementation(async () => ({ results: [], integrationId: null }))
  tripService = new TripService()

  // Default transit mock — no itineraries (tests opt in)
  mockGetIntermodalRoute.mockImplementation(async () => ({
    itineraries: [],
    metadata: { searchWindow: 3600 },
  }))
  // Default routing mock — returns a basic walking route
  mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))
  // Default parking search — no results (parking feature is opt-in)
  mockSearchByCategory.mockImplementation(async () => [])
})

// ── Tests ────────────────────────────────────────────────────────────────────

describe('TripService — mode generation', () => {
  test('transit mode generates only transit', () => {
    // Access private method via prototype
    const modes = modesToGenerate('transit')
    expect(modes).toEqual(['transit'])
  })

  test('multi mode includes transit', () => {
    const modes = modesToGenerate('multi')
    expect(modes).toContain('transit')
    expect(modes).toContain('walking')
    expect(modes).toContain('driving')
    expect(modes).toContain('biking')
  })

  test('walking mode does not include transit', () => {
    const modes = modesToGenerate('walking')
    expect(modes).not.toContain('transit')
  })

  test('default mode (undefined) does not include transit', () => {
    const modes = modesToGenerate(undefined)
    expect(modes).not.toContain('transit')
  })

  test('shared rides are planned even when parking-aware routing is on', async () => {
    // Regression: useKnownParkingLocations swaps biking out of the mode loop
    // for the parking-aware variant, which used to silently skip the shared
    // bike/scooter query — a docked rental needs no parking.
    const spy = spyOn(tripService as any, 'planSharedVehicleTrips')
      .mockResolvedValue([])
    try {
      await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        routingPreferences: { useKnownParkingLocations: true } as any,
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })
      expect(spy).toHaveBeenCalled()
    } finally {
      spy.mockRestore()
    }
  })
})


describe('TripService — planTrip with transit', () => {
  test('transit mode calls transit routing service', async () => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary()],
      metadata: { searchWindow: 3600 },
    }))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    // Should produce at least one trip candidate
    expect(response.trips.length).toBeGreaterThanOrEqual(1)
    expect(mockGetIntermodalRoute).toHaveBeenCalled()
  })

  test('multi mode generates transit among other candidates', async () => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary()],
      metadata: { searchWindow: 3600 },
    }))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'multi',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    // multi generates walking, driving, biking, transit
    // All should attempt routing (at least walking + transit should succeed)
    expect(response.trips.length).toBeGreaterThanOrEqual(1)
    expect(mockGetIntermodalRoute).toHaveBeenCalled()
    expect(mockGetRoute).toHaveBeenCalled()
  })

  test('transit failure in multi mode still returns other trips', async () => {
    mockGetIntermodalRoute.mockImplementation(async () => {
      throw new Error('MOTIS unavailable')
    })

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'multi',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    // Should still have walking/driving/biking trips
    expect(response.trips.length).toBeGreaterThanOrEqual(1)
  })

  test('a rail leg reads by its branch, with the train number on the trip', async () => {
    mockGetRoutesForStop.mockImplementation(async () => [
      { routeId: '9', feedId: '38', routeShortName: null, routeLongName: 'Port Washington Branch', routeType: 2 },
    ])
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [{
          mode: 'REGIONAL_RAIL',
          transitLeg: true,
          from: { name: 'Penn Station', lat: 35.21, lng: -80.85, stopId: '38_237' },
          to: { name: 'Flushing-Main St', lat: 35.225, lng: -80.845, stopId: '38_55' },
          startTime: '2026-01-15T08:00:00Z',
          endTime: '2026-01-15T08:20:00Z',
          duration: 1200,
          distance: 15000,
          routeId: '38_9',
          routeShortName: '354',
          routeLongName: 'Port Washington Branch',
          headsign: 'Port Washington',
        }],
      })],
      metadata: { searchWindow: 3600 },
    }))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    const td = response.trips[0].trip.segments
      .find((s) => s.mode === 'transit')!.details!.transitDetails!
    expect(mockGetRoutesForStop).toHaveBeenCalledWith('38', '237')
    expect(td.shortName).toBe('Port Washington Branch')
    expect(td.route.shortName).toBeUndefined()
    expect(td.trip.shortName).toBe('354')
  })

  test('ranks trips by duration (fastest first)', async () => {
    // Walking: slow
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1000, 720))

    // Transit: faster
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [
        makeTransitItinerary({
          duration: 1800,
          legs: [
            {
              mode: 'BUS',
              transitLeg: true,
              from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'sa' },
              to: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'sb' },
              startTime: '2026-01-15T08:00:00Z',
              endTime: '2026-01-15T08:30:00Z',
              duration: 1800,
              distance: 5000,
              routeShortName: '9X',
              headsign: 'NoDa',
              agencyName: 'CATS',
            },
          ],
        }),
      ],
      metadata: { searchWindow: 3600 },
    }))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'multi',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    expect(response.trips.length).toBeGreaterThanOrEqual(1)
    // All trips should have rank assigned
    response.trips.forEach((trip) => {
      expect(trip.rank).toBeGreaterThan(0)
    })
  })
})


// ── Per-waypoint time constraints ────────────────────────────────────────────

describe('TripService — time constraints', () => {
  describe('applyWaypointTimeConstraints', () => {
    test('departAfter delays departure when current time is earlier', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          departAfter: '2026-01-15T09:00:00Z',
        },
        1,
        {
          currentTime: '2026-01-15T08:30:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      // Should wait until 09:00
      expect(result.state.currentTime).toBe('2026-01-15T09:00:00.000Z')
      expect(result.warnings).toHaveLength(0)
    })

    test('departAfter is no-op when current time is later', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          departAfter: '2026-01-15T08:00:00Z',
        },
        0,
        {
          currentTime: '2026-01-15T08:30:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      // Should keep original time
      expect(result.state.currentTime).toBe('2026-01-15T08:30:00.000Z')
      expect(result.warnings).toHaveLength(0)
    })

    test('arriveBy generates warning when arriving late', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          arriveBy: '2026-01-15T08:00:00Z',
        },
        1,
        {
          currentTime: '2026-01-15T08:15:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      expect(result.warnings).toHaveLength(1)
      expect(result.warnings[0].type).toBe('time_constraint_violated')
      expect(result.warnings[0].waypointIndex).toBe(1)
      expect(result.warnings[0].overshootSeconds).toBe(900) // 15 min late
    })

    test('arriveBy generates no warning when on time', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          arriveBy: '2026-01-15T09:00:00Z',
        },
        1,
        {
          currentTime: '2026-01-15T08:30:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      expect(result.warnings).toHaveLength(0)
    })

    test('dwellTime adds wait time at waypoint', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          dwellTime: 30, // 30 minutes
        },
        1,
        {
          currentTime: '2026-01-15T08:00:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      // 08:00 + 30 min = 08:30
      expect(result.state.currentTime).toBe('2026-01-15T08:30:00.000Z')
    })

    test('dwellTime + departAfter: dwell first, then wait if needed', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
          dwellTime: 10, // 10 minutes → 08:10
          departAfter: '2026-01-15T09:00:00Z', // but can't leave until 09:00
        },
        1,
        {
          currentTime: '2026-01-15T08:00:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      // Dwell takes us to 08:10, departAfter pushes to 09:00
      expect(result.state.currentTime).toBe('2026-01-15T09:00:00.000Z')
    })

    test('no constraints returns state unchanged', () => {
      const result = applyWaypointTimeConstraints(
        {
          location: { lat: 35.21, lng: -80.85 },
          type: 'via',
        },
        0,
        {
          currentTime: '2026-01-15T08:00:00Z',
          currentLocation: { lat: 35.21, lng: -80.85 },
          currentMode: 'walking',
        },
      )

      expect(result.state.currentTime).toBe('2026-01-15T08:00:00.000Z')
      expect(result.warnings).toHaveLength(0)
    })
  })

  describe('planTrip with time constraints', () => {
    test('three-stop trip with dwellTime at intermediate stop', async () => {
      const middleStop = {
        location: { lat: 35.218, lng: -80.852 },
        type: 'via' as const,
        label: 'Coffee Shop',
        dwellTime: 15, // 15 minute coffee break
      }

      // Walking: 6 min per segment
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, middleStop, CHARLOTTE_DEST],
        selectedMode: 'walking',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      const trip = response.trips[0].trip

      // Trip should include time for walking + dwell + walking
      // Segment 1: 6 min walk. Dwell: 15 min. Segment 2: 6 min walk = 27 min total
      expect(trip.tripStats.totalDuration).toBeGreaterThanOrEqual(360 + 360) // at least both walks
    })

    test('final waypoint arriveBy generates warning if late', async () => {
      // Walking: 12 min
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1000, 720))

      const response = await tripService.planTrip({
        waypoints: [
          CHARLOTTE_ORIGIN,
          {
            ...CHARLOTTE_DEST,
            arriveBy: '2026-01-15T08:05:00Z', // want to arrive by 08:05 (impossible with 12 min walk)
          },
        ],
        selectedMode: 'walking',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      const trip = response.trips[0].trip
      expect(trip.warnings).toBeDefined()
      expect(trip.warnings!.length).toBeGreaterThanOrEqual(1)
      expect(trip.warnings![0].type).toBe('time_constraint_violated')
    })

    test('origin departAfter delays the trip start', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

      const response = await tripService.planTrip({
        waypoints: [
          {
            ...CHARLOTTE_ORIGIN,
            departAfter: '2026-01-15T10:00:00Z', // Don't leave until 10:00
          },
          CHARLOTTE_DEST,
        ],
        selectedMode: 'walking',
        preferredDepartureTime: '2026-01-15T08:00:00Z', // Would normally depart 08:00
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      const trip = response.trips[0].trip
      // Trip should start at 10:00 due to departAfter, not 08:00
      expect(trip.earliestStartTime).toBe('2026-01-15T10:00:00.000Z')
    })
  })
})

// ── Trip scoring ─────────────────────────────────────────────────────────────

/** Hops to a stop are short; going the whole way without transit takes hours, so riding stays worthwhile. */
const routeSlowlyEndToEnd = async (points: { value: [number, number] }[]) => {
  const [from, to] = [points[0], points[points.length - 1]].map(({ value: [lat, lng] }) => ({ lat, lng }))
  return metersBetween(from, to) > 1_500 ? makeBasicWalkRoute(30_000, 10_800) : makeBasicWalkRoute(300, 240)
}

describe('TripService — scoring', () => {
  describe('scoreTrip dimensions', () => {
    test('short trip scores higher on time than long trip', () => {
      const now = new Date()
      const shortTrip = {
        tripStats: {
          totalDuration: 300,
          totalDistance: 500,
        },
        latestEndTime: new Date(now.getTime() + 300_000).toISOString(),
        segments: [],
      } as any

      const longTrip = {
        tripStats: {
          totalDuration: 3600,
          totalDistance: 5000,
        },
        latestEndTime: new Date(now.getTime() + 3_600_000).toISOString(),
        segments: [],
      } as any

      const ref = now.toISOString()
      const shortScore = scoreTime(shortTrip, ref)
      const longScore = scoreTime(longTrip, ref)

      expect(shortScore).toBeGreaterThan(longScore)
      expect(shortScore).toBeGreaterThan(0)
      expect(shortScore).toBeLessThanOrEqual(1)
    })

    test('free trip scores 1.0 on cost', () => {
      const trip = { tripStats: {} } as any
      const score = scoreCost(trip)
      expect(score).toBe(1)
    })

    test('expensive trip scores lower on cost', () => {
      const cheapTrip = {
        tripStats: { totalCost: { value: 2, currency: 'USD' } },
      } as any
      const expensiveTrip = {
        tripStats: { totalCost: { value: 20, currency: 'USD' } },
      } as any

      const cheapScore = scoreCost(cheapTrip)
      const expensiveScore = scoreCost(expensiveTrip)

      expect(cheapScore).toBeGreaterThan(expensiveScore)
    })

    test('zero-emission trip scores 1.0 on environmental', () => {
      const trip = { tripStats: {} } as any
      const score = scoreEnvironmental(trip)
      expect(score).toBe(1)
    })

    test('driving scores lower on environmental than walking', () => {
      const walkTrip = { tripStats: { totalCo2: 0 } } as any
      const driveTrip = { tripStats: { totalCo2: 2400 } } as any // 10km driving

      const walkScore = scoreEnvironmental(walkTrip)
      const driveScore = scoreEnvironmental(driveTrip)

      expect(walkScore).toBeGreaterThan(driveScore)
    })

    test('trip with no transfers scores higher on comfort', () => {
      const noTransfer = {
        segments: [{ mode: 'transit' }],
        tripStats: { totalWalkingDistance: 200 },
      } as any
      const multiTransfer = {
        segments: [{ mode: 'transit' }],
        tripStats: { totalWalkingDistance: 1500, totalTransfers: 3 },
      } as any

      const noTransferScore = scoreComfort(noTransfer)
      const multiTransferScore = scoreComfort(multiTransfer)

      expect(noTransferScore).toBeGreaterThan(multiTransferScore)
    })

    test('pure walking trips get full comfort score', () => {
      const walkTrip = {
        segments: [{ mode: 'walking' }],
        tripStats: { totalWalkingDistance: 3000 },
      } as any
      const score = scoreComfort(walkTrip)
      expect(score).toBe(1)
    })
  })

  describe('direct ranking sorts', () => {
    test('shortest sorts by duration, not weighted score', () => {
      const now = new Date()
      const candidates = [
        {
          trip: {
            tripStats: { totalDuration: 3240 }, // 54 min
            latestEndTime: new Date(now.getTime() + 3_240_000).toISOString(),
            segments: [{ mode: 'biking' }],
          },
          score: { overall: 0, time: 0.185, cost: 1, comfort: 1, environmental: 1, safety: 0.5 },
        },
        {
          trip: {
            tripStats: { totalDuration: 600 }, // 10 min
            latestEndTime: new Date(now.getTime() + 600_000).toISOString(),
            segments: [{ mode: 'driving' }],
          },
          score: { overall: 0, time: 1, cost: 0.5, comfort: 0.5, environmental: 0.3, safety: 0.5 },
        },
      ] as any[];

      rankByMetric(candidates, (c: any) => c.trip.tripStats.totalDuration)

      // 10-min trip must rank higher than 54-min trip
      expect(candidates[1].score.overall).toBeGreaterThan(candidates[0].score.overall)
    })

    test('cheapest sorts by cost, not weighted score', () => {
      const candidates = [
        {
          trip: {
            tripStats: { totalDuration: 300, totalCost: { value: 15, currency: 'USD' } },
            segments: [{ mode: 'driving' }],
          },
          score: { overall: 0, time: 0.9, cost: 0.4, comfort: 0.5, environmental: 0.3, safety: 0.5 },
        },
        {
          trip: {
            tripStats: { totalDuration: 1800, totalCost: { value: 2, currency: 'USD' } },
            segments: [{ mode: 'transit' }],
          },
          score: { overall: 0, time: 0.3, cost: 0.83, comfort: 0.5, environmental: 0.7, safety: 0.5 },
        },
      ] as any[];

      rankByMetric(candidates, (c: any) => c.trip.tripStats.totalCost?.value ?? 0)

      // $2 trip must rank higher than $15 trip
      expect(candidates[1].score.overall).toBeGreaterThan(candidates[0].score.overall)
    })
  })

  describe('computeOverallScore (balanced)', () => {
    test('balanced mode weights all dimensions', () => {
      const score: any = {
        time: 0.5,
        cost: 0.5,
        comfort: 0.5,
        environmental: 0.5,
        safety: 0.5,
      }

      const overall = computeOverallScore(score)
      // All at 0.5 → overall should be 0.5
      expect(overall).toBeCloseTo(0.5, 5)
    })

    test('time has highest weight in balanced mode', () => {
      const highTime: any = {
        time: 1.0,
        cost: 0.0,
        comfort: 0.0,
        environmental: 0.0,
        safety: 0.0,
      }
      const highEnv: any = {
        time: 0.0,
        cost: 0.0,
        comfort: 0.0,
        environmental: 1.0,
        safety: 0.0,
      }

      const timeOverall = computeOverallScore(highTime)
      const envOverall = computeOverallScore(highEnv)

      // time weight (0.45) > environmental weight (0.15)
      expect(timeOverall).toBeGreaterThan(envOverall)
    })

    test('balanced weights sum to 1.0', () => {
      const weights = scoringModule.getScoreWeights()
      const sum = Object.values(weights).reduce(
        (a: number, b: number) => a + b,
        0,
      )
      expect(sum).toBeCloseTo(1.0, 5)
    })
  })

  describe('calculateStats', () => {
    test('counts walking distance', () => {
      const segments = [
        { mode: 'walking', duration: 300, distance: 400, co2: 0 },
        { mode: 'transit', duration: 1200, distance: 5000, co2: 250 },
        { mode: 'walking', duration: 200, distance: 200, co2: 0 },
      ] as any[]

      const stats = calculateStats(segments)
      expect(stats.totalWalkingDistance).toBe(600)
    })

    test('counts transfers (boardings - 1)', () => {
      const segments = [
        { mode: 'walking', duration: 300, distance: 250, co2: 0 },
        { mode: 'transit', duration: 600, distance: 3000, co2: 150 },
        { mode: 'walking', duration: 120, distance: 100, co2: 0 },
        { mode: 'transit', duration: 600, distance: 2000, co2: 100 },
        { mode: 'walking', duration: 200, distance: 150, co2: 0 },
      ] as any[]

      const stats = calculateStats(segments)
      expect(stats.totalTransfers).toBe(1) // 2 boardings - 1
    })

    test('single transit segment has 0 transfers', () => {
      const segments = [
        { mode: 'walking', duration: 300, distance: 250, co2: 0 },
        { mode: 'transit', duration: 1200, distance: 5000, co2: 250 },
        { mode: 'walking', duration: 200, distance: 200, co2: 0 },
      ] as any[]

      const stats = calculateStats(segments)
      // 1 boarding - 1 = 0, should be undefined (not 0)
      expect(stats.totalTransfers).toBeUndefined()
    })

    test('walking-only trip has no transfers or walking distance', () => {
      const segments = [
        { mode: 'walking', duration: 600, distance: 800, co2: 0 },
      ] as any[]

      const stats = calculateStats(segments)
      expect(stats.totalWalkingDistance).toBe(800)
      expect(stats.totalTransfers).toBeUndefined()
    })
  })

  describe('safety scoring', () => {
    test('uses edge data for safety score when available', () => {
      const trip = {
        segments: [
          {
            mode: 'biking',
            distance: 1000,
            duration: 300,
            edgeSegments: [
              {
                startDistance: 0,
                endDistance: 600,
                roadClass: 'cycleway',
                surface: 'paved_smooth',
                bikeNetwork: 'local',
                bikePriority: 0.8,
              },
              {
                startDistance: 600,
                endDistance: 1000,
                roadClass: 'primary',
                surface: 'paved_smooth',
              },
            ],
          },
        ],
        tripStats: { totalDuration: 300, totalDistance: 1000 },
      } as any

      const safety = scoreSafety(trip)
      expect(safety).toBeGreaterThan(0.5) // cycleway segment dominates
      expect(safety).toBeLessThan(1.0)
    })

    test('falls back to mode defaults when no edge data', () => {
      const trip = {
        segments: [{ mode: 'biking', distance: 1000, duration: 300 }],
        tripStats: { totalDuration: 300, totalDistance: 1000 },
      } as any

      const safety = scoreSafety(trip)
      expect(safety).toBe(0.5) // biking default
    })

    test('transit segments score 1.0 safety', () => {
      const trip = {
        segments: [{ mode: 'transit', distance: 5000, duration: 600 }],
        tripStats: { totalDuration: 600, totalDistance: 5000 },
      } as any

      const safety = scoreSafety(trip)
      expect(safety).toBe(1.0)
    })

    test('dangerous road classes lower safety score', () => {
      const safeTrip = {
        segments: [
          {
            mode: 'biking',
            distance: 1000,
            duration: 300,
            edgeSegments: [
              { startDistance: 0, endDistance: 1000, roadClass: 'cycleway', surface: 'paved_smooth' },
            ],
          },
        ],
        tripStats: { totalDuration: 300, totalDistance: 1000 },
      } as any

      const dangerousTrip = {
        segments: [
          {
            mode: 'biking',
            distance: 1000,
            duration: 300,
            edgeSegments: [
              { startDistance: 0, endDistance: 1000, roadClass: 'trunk', surface: 'paved_smooth' },
            ],
          },
        ],
        tripStats: { totalDuration: 300, totalDistance: 1000 },
      } as any

      const safeSafety = scoreSafety(safeTrip)
      const dangerousSafety = scoreSafety(dangerousTrip)
      expect(safeSafety).toBeGreaterThan(dangerousSafety)
    })
  })

  describe('end-to-end scoring in planTrip', () => {
    test('trips have populated score dimensions', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 3600 },
      }))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'walking',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      const score = response.trips[0].score
      expect(score.overall).toBeGreaterThan(0)
      expect(score.time).toBeGreaterThan(0)
      expect(score.time).toBeLessThanOrEqual(1)
      expect(score.environmental).toBe(1) // walking → zero emissions
    })

    test('sortPreference affects trip ordering', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'walking',
        sortPreference: 'greenest',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      // Walking should score very high on "greenest"
      const score = response.trips[0].score
      expect(score.environmental).toBe(1)
    })
  })

  // ── Multi-access transit strategies ─────────────────────────────────────────

  describe('multi-access transit strategies', () => {
    const bikeVehicle = {
      id: 'bike-1',
      type: 'bike' as const,
      location: { lat: 35.209, lng: -80.861 },
    }
    const carVehicle = {
      id: 'car-1',
      type: 'car' as const,
      location: { lat: 35.209, lng: -80.860 },
    }

    /** Itinerary whose access leg is a street ride (BIKE or CAR) instead of a walk. */
    function makeVehicleAccessItinerary(mode: 'BIKE' | 'CAR') {
      const itinerary = makeTransitItinerary()
      itinerary.legs[0] = {
        ...itinerary.legs[0],
        mode,
        distance: 2000,
        duration: 600,
        startTime: '2026-01-15T07:55:00Z',
        endTime: '2026-01-15T08:05:00Z',
      }
      return itinerary
    }

    const ridesToTransit = (response: MultimodalTripResponse, mode: 'biking' | 'driving') =>
      response.trips.find(({ trip }) =>
        [mode, 'transit'].every((wanted) => trip.segments.some((s) => s.mode === wanted)))

    /** Dispatch intermodal responses by pre-transit mode, like MOTIS would. */
    function mockIntermodalByAccessMode({ walkTransit = true } = {}) {
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        if (req.preTransitModes?.includes('CAR_PARKING')) {
          return {
            itineraries: [makeVehicleAccessItinerary('CAR')],
            metadata: { searchWindow: 3600 },
          }
        }
        if (req.preTransitModes?.includes('BIKE')) {
          return {
            itineraries: [makeVehicleAccessItinerary('BIKE')],
            metadata: { searchWindow: 3600 },
          }
        }
        return {
          itineraries: walkTransit ? [makeTransitItinerary()] : [],
          metadata: { searchWindow: 3600 },
        }
      })
    }

    test('generates bike+transit candidates when bike is available', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [bikeVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Should have both walk+transit and bike+transit candidates
      expect(response.trips.length).toBeGreaterThanOrEqual(2)

      const bikeTransit = ridesToTransit(response, 'biking')
      expect(bikeTransit).toBeDefined()
      const modes = bikeTransit!.trip.segments.map((s) => s.mode)
      expect(modes).toContain('biking')
      expect(modes).toContain('transit')
    })

    test('transit alone never drives, cycles or rents a bike to the stop', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        availableVehicles: [bikeVehicle, carVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const queried = mockGetIntermodalRoute.mock.calls.flatMap(([req]: any[]) => [
        ...(req.preTransitModes ?? []), ...(req.postTransitModes ?? []),
      ])
      expect(queried).not.toContain('CAR_PARKING')
      expect(queried).not.toContain('BIKE')
      expect(queried).not.toContain('RENTAL')
      expect(response.trips.length).toBeGreaterThan(0)
      for (const { trip } of response.trips) {
        expect(trip.segments.every((s) => s.mode === 'walking' || s.mode === 'transit')).toBe(true)
      }
    })

    test('excluding transit in multi skips the transit planner', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(3000, 900))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        excludedModes: ['transit', 'bikeshare'],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(mockGetIntermodalRoute).not.toHaveBeenCalled()
      expect(response.trips.some((t) => t.trip.segments.some((s) => s.mode === 'transit'))).toBe(false)
      expect(response.trips.some((t) => t.trip.segments.some((s) => s.mode === 'driving'))).toBe(true)
    })

    test('generates car+transit candidates when car is available', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [carVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThanOrEqual(2)

      const carTransit = ridesToTransit(response, 'driving')
      expect(carTransit).toBeDefined()
      const modes = carTransit!.trip.segments.map((s) => s.mode)
      expect(modes).toContain('driving')
      expect(modes).toContain('transit')
    })

    test('car+transit trip rides the registered car', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [carVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const carTransit = ridesToTransit(response, 'driving')
      expect(carTransit).toBeDefined()

      const driveSeg = carTransit!.trip.segments.find((s) => s.mode === 'driving')!
      expect(driveSeg.vehicle?.id).toBe('car-1')
    })

    test('generates both bike and car candidates when both available', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [bikeVehicle, carVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Walk + bike + car = at least 3 candidates
      expect(response.trips.length).toBeGreaterThanOrEqual(3)

      const hasBike = ridesToTransit(response, 'biking') !== undefined
      const hasCar = ridesToTransit(response, 'driving') !== undefined
      expect(hasBike).toBe(true)
      expect(hasCar).toBe(true)
    })

    test('walk-to-vehicle segment when vehicle is far from origin', async () => {
      // Vehicle is ~1km away — should include walk to vehicle
      const farBike = {
        id: 'bike-far',
        type: 'bike' as const,
        location: { lat: 35.215, lng: -80.870 },
      }

      // Walking to the bus would beat walking 1 km to the bike first.
      mockIntermodalByAccessMode({ walkTransit: false })
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 180))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [farBike],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const bikeTrip = ridesToTransit(response, 'biking')
      expect(bikeTrip).toBeDefined()

      // Walk to the bike first, then ride; walk is back-timed to end
      // exactly when the MOTIS itinerary departs
      const segs = bikeTrip!.trip.segments
      expect(segs[0].mode).toBe('walking')
      expect(segs[1].mode).toBe('biking')
      expect(new Date(segs[0].endTime).getTime()).toBe(
        new Date(segs[1].startTime).getTime(),
      )
      expect(bikeTrip!.trip.earliestStartTime).toBe(segs[0].startTime)
    })

    test('stored vehicle location is ignored when useKnownVehicleLocations is false', async () => {
      const farBike = {
        id: 'bike-far',
        type: 'bike' as const,
        location: { lat: 35.215, lng: -80.870 },
      }

      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [farBike],
        routingPreferences: { useKnownVehicleLocations: false },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Bike query runs from the origin (vehicle treated as with the user):
      // no walk-to-vehicle prefix on the bike+transit trip
      const bikeTrip = ridesToTransit(response, 'biking')
      expect(bikeTrip).toBeDefined()
      expect(bikeTrip!.trip.segments[0].mode).toBe('biking')

      // The BIKE query was anchored at the origin, not the stored location
      const bikeQuery = mockGetIntermodalRoute.mock.calls
        .map((c: any[]) => c[0])
        .find((req: any) => req.preTransitModes?.includes('BIKE'))
      expect(bikeQuery.from).toEqual(CHARLOTTE_ORIGIN.location)
    })

    test('walk-to-vehicle routing failure degrades gracefully', async () => {
      const farBike = {
        id: 'bike-far',
        type: 'bike' as const,
        location: { lat: 35.215, lng: -80.870 },
      }

      mockIntermodalByAccessMode()
      // All street routing fails — connection walk can't be planned
      mockGetRoute.mockImplementation(async () => {
        throw new Error('Route not found')
      })

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [farBike],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Walk+transit still works, and the bike trip is returned without
      // the walk-to-vehicle prefix rather than being dropped
      expect(response.trips.length).toBeGreaterThanOrEqual(1)
      const walkTransit = response.trips.find(
        (t) => !t.trip.segments.some((s) => s.mode === 'biking'),
      )
      expect(walkTransit).toBeDefined()
    })

    test('bike+transit candidate has correct timing', async () => {
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [bikeVehicle],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const bikeTrip = ridesToTransit(response, 'biking')
      expect(bikeTrip).toBeDefined()
      const bikeSeg = bikeTrip!.trip.segments.find((s) => s.mode === 'biking')!
      const transitSeg = bikeTrip!.trip.segments.find((s) => s.mode === 'transit')!

      // Bike segment must end before transit departs
      const bikeEnd = new Date(bikeSeg.endTime).getTime()
      const transitStart = new Date(transitSeg.startTime).getTime()
      expect(bikeEnd).toBeLessThanOrEqual(transitStart)
    })

    test('a vehicle parked in another city is never walked to', async () => {
      const elsewhere = { lat: 40.7128, lng: -74.006 }
      mockIntermodalByAccessMode()
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [
          { ...carVehicle, location: elsewhere },
          { ...bikeVehicle, location: elsewhere },
        ],
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.length).toBeGreaterThan(0)
      const requested = JSON.stringify([...mockGetRoute.mock.calls, ...mockGetIntermodalRoute.mock.calls])
      expect(requested).not.toContain(String(elsewhere.lat))
    })

    // Park-and-ride and bike-to-station describe the network, not the user's
    // garage. A rider who has never registered a vehicle must still be offered
    // them — MOTIS locates the parking and the rack.
    describe('without a registered vehicle', () => {
      test('offers park-and-ride', async () => {
        mockIntermodalByAccessMode()
        mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

        const response = await tripService.planTrip({
          waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
          selectedMode: 'multi',
          preferredDepartureTime: '2026-01-15T08:00:00Z',
        })

        const carTransit = ridesToTransit(response, 'driving')
        expect(carTransit).toBeDefined()
        expect(carTransit!.trip.segments.map((s) => s.mode)).toContain('transit')
      })

      test('offers bike-to-station', async () => {
        mockIntermodalByAccessMode()
        mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

        const response = await tripService.planTrip({
          waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
          selectedMode: 'multi',
          preferredDepartureTime: '2026-01-15T08:00:00Z',
        })

        const bikeTransit = ridesToTransit(response, 'biking')
        expect(bikeTransit).toBeDefined()
        expect(bikeTransit!.trip.segments.map((s) => s.mode)).toContain('transit')
      })

      test('leaves the ride untagged and records no parked vehicle', async () => {
        mockIntermodalByAccessMode()
        mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

        const response = await tripService.planTrip({
          waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
          selectedMode: 'multi',
          preferredDepartureTime: '2026-01-15T08:00:00Z',
        })

        const carTransit = ridesToTransit(response, 'driving')!
        const driveSeg = carTransit.trip.segments.find((s) => s.mode === 'driving')!
        expect(driveSeg.vehicle).toBeUndefined()
      })

      test('starts at the origin rather than a vehicle location', async () => {
        mockIntermodalByAccessMode()
        mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

        await tripService.planTrip({
          waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
          selectedMode: 'multi',
          preferredDepartureTime: '2026-01-15T08:00:00Z',
        })

        const carQuery = mockGetIntermodalRoute.mock.calls
          .map(([req]: any[]) => req)
          .find((req: any) => req.preTransitModes?.includes('CAR_PARKING'))
        expect(carQuery).toBeDefined()
        expect(carQuery.from).toEqual(CHARLOTTE_ORIGIN.location)
      })

      test('allows the drive and the walk from the lot within one pre-transit budget', async () => {
        mockIntermodalByAccessMode()
        mockGetRoute.mockImplementation(routeSlowlyEndToEnd)

        await tripService.planTrip({
          waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
          selectedMode: 'multi',
          preferredDepartureTime: '2026-01-15T08:00:00Z',
        })

        // MOTIS caps the whole pre-transit chain, and for CAR_PARKING that is
        // drive + walk-to-stop. Left unset it defaults to 900s, which an
        // ordinary park-and-ride exceeds — so the query returns nothing.
        const queries = mockGetIntermodalRoute.mock.calls.map(([req]: any[]) => req)
        for (const mode of ['CAR_PARKING', 'BIKE']) {
          const q = queries.find((req: any) => req.preTransitModes?.includes(mode))
          expect(q.maxPreTransitTime).toBeGreaterThanOrEqual(1080)
        }
      })
    })
  })

  // ── Multi strategy coverage ─────────────────────────────────────────────────

  describe('multi shows each strategy once', () => {
    /** Three walk+transit departures on distinct lines, plus a bike access. */
    function mockManyWalkVariants() {
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        if (req.preTransitModes?.includes('BIKE') && !req.requireBikeTransport) {
          const bike = makeTransitItinerary()
          bike.legs[0] = { ...bike.legs[0], mode: 'BIKE', distance: 2000, duration: 600 }
          return { itineraries: [bike], metadata: { searchWindow: 3600 } }
        }
        if (req.preTransitModes?.includes('CAR_PARKING') || req.requireBikeTransport) {
          return { itineraries: [], metadata: { searchWindow: 3600 } }
        }
        // Distinct stop pairs, so these are real alternatives rather than
        // interchangeable routes over the same track (which merge into "4 or 5").
        const variants = ['9X', '7', '4'].map((route, i) => {
          const it = makeTransitItinerary()
          const board = { name: `Stop A${i}`, lat: 35.21 + i * 0.01, lng: -80.85, stopId: `stop-a${i}` }
          const alight = { name: `Stop B${i}`, lat: 35.225 + i * 0.01, lng: -80.845, stopId: `stop-b${i}` }
          it.duration = 1800 + i * 300
          it.endTime = `2026-01-15T08:${30 + i * 5}:00Z`
          it.legs[0] = { ...it.legs[0], to: board }
          it.legs[1] = {
            ...it.legs[1],
            from: board,
            to: alight,
            routeShortName: route,
            routeLongName: `Line ${route}`,
            routeId: `route-${route}`,
            tripId: `trip-${route}`,
            duration: 1200 + i * 300,
            endTime: `2026-01-15T08:${25 + i * 5}:00Z`,
          }
          it.legs[2] = { ...it.legs[2], from: alight, startTime: `2026-01-15T08:${25 + i * 5}:00Z` }
          return it
        })
        return { itineraries: variants, metadata: { searchWindow: 3600 } }
      })
    }

    const strategyOf = (trip: any) => {
      const segs = trip.segments
      const ride = segs.find((s: any) => s.mode !== 'walking' && s.mode !== 'transit')
      return ride ? ride.mode : 'walk'
    }

    test('multi keeps one per strategy rather than many of the best one', async () => {
      mockManyWalkVariants()
      mockSearchByCategory.mockImplementation(async () => [])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const transitTrips = response.trips
        .map((t) => t.trip)
        .filter((t) => t.segments.some((s) => s.mode === 'transit'))
      const counts = transitTrips.reduce<Record<string, number>>((acc, t) => {
        const k = strategyOf(t)
        acc[k] = (acc[k] || 0) + 1
        return acc
      }, {})

      for (const [strategy, n] of Object.entries(counts)) {
        expect(`${strategy}=${n}`).toBe(`${strategy}=1`)
      }
    })

    test('a transit search still offers the alternative departures', async () => {
      mockManyWalkVariants()
      mockSearchByCategory.mockImplementation(async () => [])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const walkTransit = response.trips
        .map((t) => t.trip)
        .filter((t) => t.segments.some((s) => s.mode === 'transit') &&
          !t.segments.some((s) => s.mode === 'biking' || s.mode === 'driving'))
      expect(walkTransit.length).toBeGreaterThan(1)
    })
  })

  // ── Bike carried onto transit ───────────────────────────────────────────────

  describe('bike carried onto transit', () => {
    const destRack = {
      geometry: { value: { center: { lat: 35.2262, lng: -80.8438 } } },
      name: { value: 'Destination bike rack' },
      tags: {},
    }

    /** MOTIS answers a carry-on query with ride → transit → ride. */
    function mockCarryOn({ carriageAllowed, walkTransit = true }: { carriageAllowed: boolean; walkTransit?: boolean }) {
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        if (req.requireBikeTransport) {
          const metadata = { searchWindow: 3600, requireBikeTransport: true }
          if (!carriageAllowed) return { itineraries: [], metadata }
          const itinerary = makeTransitItinerary()
          itinerary.legs[0] = {
            ...itinerary.legs[0],
            mode: 'BIKE',
            distance: 1800,
            duration: 480,
          }
          itinerary.legs[2] = {
            ...itinerary.legs[2],
            mode: 'BIKE',
            distance: 1500,
            duration: 420,
          }
          return { itineraries: [itinerary], metadata }
        }
        return {
          itineraries: walkTransit ? [makeTransitItinerary()] : [],
          metadata: { searchWindow: 3600 },
        }
      })
    }

    const carryOnTrip = (response: any) =>
      response.trips.find(
        (t: any) =>
          t.trip.segments.filter((s: any) => s.mode === 'biking').length >= 1 &&
          t.trip.segments.some((s: any) => s.mode === 'transit') &&
          t.trip.segments[0].mode === 'biking',
      )

    const plan = () =>
      tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

    test('rides on, rides off, and locks up at the destination', async () => {
      mockCarryOn({ carriageAllowed: true })
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const trip = carryOnTrip(await plan())
      expect(trip).toBeDefined()

      const modes = trip!.trip.segments.map((s: any) => s.mode)
      expect(modes[0]).toBe('biking')
      expect(modes).toContain('transit')
      // The closing ride ends at the rack, and the trip walks in from there.
      expect(modes[modes.length - 1]).toBe('walking')
      const lastRide = trip!.trip.segments.findLast((s: any) => s.mode === 'biking')
      expect(lastRide.end.label).toBe('Destination bike rack')
    })

    test('is not offered when the services do not allow carriage', async () => {
      mockCarryOn({ carriageAllowed: false })
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const response = await plan()
      const carried = response.trips.find(
        (t: any) => t.trip.segments[0].mode === 'biking' &&
          t.trip.segments.some((s: any) => s.mode === 'transit') &&
          t.trip.segments.findLast((s: any) => s.mode === 'biking') !==
            t.trip.segments.find((s: any) => s.mode === 'biking'),
      )
      expect(carried).toBeUndefined()
    })

    test('is not offered when the provider never confirms it enforced carriage', async () => {
      // An older Barrelman drops the flag and answers as an ordinary
      // bike-both-ends query — permission we never actually checked.
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        const itinerary = makeTransitItinerary()
        if (req.postTransitModes?.includes('BIKE')) {
          itinerary.legs[0] = { ...itinerary.legs[0], mode: 'BIKE', distance: 1800, duration: 480 }
          itinerary.legs[2] = { ...itinerary.legs[2], mode: 'BIKE', distance: 1500, duration: 420 }
        }
        return { itineraries: [itinerary], metadata: { searchWindow: 3600 } }
      })
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const carried = (await plan()).trips.find((t: any) => {
        const rides = t.trip.segments.filter((s: any) => s.mode === 'biking')
        return rides.length > 1 && t.trip.segments.some((s: any) => s.mode === 'transit')
      })
      expect(carried).toBeUndefined()
    })

    test('is offered again once the provider starts confirming carriage', async () => {
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [makeTransitItinerary()],
        metadata: { searchWindow: 3600 },
      }))
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))
      await plan()

      mockCarryOn({ carriageAllowed: true })
      expect(carryOnTrip(await plan())).toBeDefined()
    })

    test('keeps carrying the bike on later legs of a multi-stop trip', async () => {
      mockCarryOn({ carriageAllowed: true, walkTransit: false })
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(routeSlowlyEndToEnd)
      const stop = { ...CHARLOTTE_DEST, type: 'via' as const }
      const end = { ...CHARLOTTE_DEST, location: { lat: 35.26, lng: -80.8 } }

      await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, stop, end],
        selectedMode: 'multi',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const carriedTo = mockGetIntermodalRoute.mock.calls
        .map(([req]: any[]) => req)
        .filter((req: any) => req.requireBikeTransport)
        .map((req: any) => req.to)
      expect(carriedTo).toContainEqual(end.location)
    })

    test('asks MOTIS to require carriage rather than assuming it', async () => {
      mockCarryOn({ carriageAllowed: true })
      mockSearchByCategory.mockImplementation(async () => [destRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      await plan()

      const carryQuery = mockGetIntermodalRoute.mock.calls
        .map(([req]: any[]) => req)
        .find((req: any) => req.postTransitModes?.includes('BIKE'))
      expect(carryQuery).toBeDefined()
      expect(carryQuery.requireBikeTransport).toBe(true)
    })
  })

  // ── Bike parking before boarding ────────────────────────────────────────────

  describe('bike parking before boarding transit', () => {
    const stationRack = {
      geometry: { value: { center: { lat: 35.2103, lng: -80.8496 } } },
      name: { value: 'Stop A bike rack' },
      tags: {},
    }
    const bikeVehicle = {
      id: 'bike-1',
      type: 'bike' as const,
      location: { lat: 35.209, lng: -80.861 },
    }

    /** MOTIS rides the bike to Stop A and says nothing about parking it.
     *  The ride leaves when asked and boards ten minutes later, so routing a
     *  rack detour into it still fits after the requested departure. */
    function mockBikeAccessItinerary() {
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        if (req.preTransitModes?.includes('BIKE')) {
          const itinerary = makeTransitItinerary()
          itinerary.legs[0] = {
            ...itinerary.legs[0],
            mode: 'BIKE',
            distance: 2000,
            duration: 600,
            startTime: '2026-01-15T08:00:00Z',
            endTime: '2026-01-15T08:10:00Z',
          }
          itinerary.legs[1] = {
            ...itinerary.legs[1],
            startTime: '2026-01-15T08:10:00Z',
          }
          return { itineraries: [itinerary], metadata: { searchWindow: 3600 } }
        }
        return {
          itineraries: [makeTransitItinerary()],
          metadata: { searchWindow: 3600 },
        }
      })
    }

    function bikeTransitTrip(response: any) {
      return response.trips.find(
        (t: any) =>
          t.trip.segments.some((s: any) => s.mode === 'biking') &&
          t.trip.segments.some((s: any) => s.mode === 'transit'),
      )
    }

    const plan = (useKnownParkingLocations: boolean) =>
      tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'multi',
        availableVehicles: [bikeVehicle],
        routingPreferences: { useKnownParkingLocations },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

    test('the ride ends at a rack and walks in to the stop', async () => {
      mockBikeAccessItinerary()
      mockSearchByCategory.mockImplementation(async () => [stationRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const trip = bikeTransitTrip(await plan(true))
      expect(trip).toBeDefined()

      const segs = trip!.trip.segments
      const rideIdx = segs.findIndex((s: any) => s.mode === 'biking')
      expect(segs[rideIdx].end.label).toBe('Stop A bike rack')
      expect(segs[rideIdx + 1].mode).toBe('walking')
      expect(segs[rideIdx + 2].mode).toBe('transit')

      expect(segs[rideIdx].end.location).toEqual(stationRack.geometry.value.center)
    })

    test('locks the bike, then walks in without missing the boarding', async () => {
      mockBikeAccessItinerary()
      mockSearchByCategory.mockImplementation(async () => [stationRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const segs = bikeTransitTrip(await plan(true))!.trip.segments
      const rideIdx = segs.findIndex((s: any) => s.mode === 'biking')
      const ride = segs[rideIdx]
      const walkIn = segs[rideIdx + 1]
      const board = segs.find((s: any) => s.mode === 'transit')!

      const at = (t: string) => new Date(t).getTime()
      expect(at(walkIn.startTime) - at(ride.endTime)).toBe(60_000)
      expect(at(walkIn.endTime)).toBeLessThanOrEqual(at(board.startTime))
    })

    test('drops a boarding the rack detour can only make by leaving early', async () => {
      mockGetIntermodalRoute.mockImplementation(async (req: any) => {
        if (req.preTransitModes?.includes('BIKE')) {
          const itinerary = makeTransitItinerary()
          // Five minutes of riding, then straight onto the bus — no room to
          // detour via a rack without setting off before the rider can.
          itinerary.legs[0] = {
            ...itinerary.legs[0],
            mode: 'BIKE',
            distance: 1000,
            duration: 300,
            startTime: '2026-01-15T08:00:00Z',
            endTime: '2026-01-15T08:05:00Z',
          }
          return { itineraries: [itinerary], metadata: { searchWindow: 3600 } }
        }
        return { itineraries: [makeTransitItinerary()], metadata: { searchWindow: 3600 } }
      })
      mockSearchByCategory.mockImplementation(async () => [stationRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      expect(bikeTransitTrip(await plan(true))).toBeUndefined()
    })

    test('drops the trip when the stop has no rack', async () => {
      mockBikeAccessItinerary()
      mockSearchByCategory.mockImplementation(async () => [])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      expect(bikeTransitTrip(await plan(true))).toBeUndefined()
    })

    test('leaves the ride alone when known parking locations are off', async () => {
      mockBikeAccessItinerary()
      mockSearchByCategory.mockImplementation(async () => [stationRack])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 240))

      const trip = bikeTransitTrip(await plan(false))
      expect(trip).toBeDefined()
      const segs = trip!.trip.segments
      const rideIdx = segs.findIndex((s: any) => s.mode === 'biking')
      expect(segs[rideIdx + 1].mode).toBe('transit')
    })
  })

  // ── Parking-aware driving ───────────────────────────────────────────────────

  describe('parking-aware driving', () => {
    // Mock Place objects with geometry.value.center (matches real Place type)
    const mockParking = [
      {
        geometry: { value: { center: { lat: 35.2265, lng: -80.8435 } } },
        name: { value: 'NoDa Parking Deck' },
        tags: { fee: 'yes' },
      },
      {
        geometry: { value: { center: { lat: 35.2268, lng: -80.8440 } } },
        name: { value: 'Street Parking' },
        tags: {},
      },
    ]

    test('generates drive-to-parking + walk when useKnownParkingLocations is true', async () => {
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Should have both direct driving AND parking-aware driving candidates
      expect(response.trips.length).toBeGreaterThanOrEqual(2)

      // Find the parking trip (it has walking as the last segment)
      const parkingTrip = response.trips.find((t) => {
        const segs = t.trip.segments
        return (
          segs.length >= 2 &&
          segs[segs.length - 1].mode === 'walking' &&
          segs.some((s) => s.mode === 'driving')
        )
      })
      expect(parkingTrip).toBeDefined()

      // The parking trip should have: drive → walk
      const segs = parkingTrip!.trip.segments
      const driveSeg = segs.find((s) => s.mode === 'driving')!
      const walkSeg = segs[segs.length - 1]
      expect(driveSeg).toBeDefined()
      expect(walkSeg.mode).toBe('walking')
    })

    test('prices only the nearest lot on a long drive', async () => {
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))
      const raleigh = { ...CHARLOTTE_ORIGIN, location: { lat: 35.7796, lng: -78.6382 } }

      await tripService.planTrip({
        waypoints: [raleigh, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const drives = mockGetRoute.mock.calls.filter(([, profile]) => profile === 'auto')
      expect(drives).toHaveLength(1)
    })

    test('drives to the door when there is nowhere to park', async () => {
      mockSearchByCategory.mockImplementation(async () => [])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(response.trips.some((t) => t.trip.segments.some((s) => s.mode === 'driving'))).toBe(true)
    })

    test('drives to the door of a house without looking for a lot', async () => {
      const areas = spyOn(arrivalPointsModule, 'buildingAt').mockImplementation(async () => ({
        id: 'way/1', tags: { building: 'yes' }, areaM2: 190, distanceM: 0, detached: true,
      }))
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })
      areas.mockRestore()

      expect(mockSearchByCategory).not.toHaveBeenCalled()
      const drive = response.trips.find((t) => t.trip.segments.some((s) => s.mode === 'driving'))
      expect(drive?.trip.segments.map((s) => s.mode)).toEqual(['driving'])
    })

    test('does not search parking when useKnownParkingLocations is false', async () => {
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: false },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Parking search should not have been called
      expect(mockSearchByCategory).not.toHaveBeenCalled()
    })

    test('does not search parking when preference is not set', async () => {
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(mockSearchByCategory).not.toHaveBeenCalled()
    })

    test('searches with amenity/parking preset', async () => {
      mockSearchByCategory.mockImplementation(async () => mockParking)
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      expect(mockSearchByCategory).toHaveBeenCalledTimes(1)
      const [presetId, options] = mockSearchByCategory.mock.calls[0]
      expect(presetId).toBe('amenity/parking')
      expect(options.bounds).toBeDefined()
      expect(options.bounds.north).toBeGreaterThan(options.bounds.south)
    })

    test('returns null parking trip when no parking found', async () => {
      mockSearchByCategory.mockImplementation(async () => [])
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Only the direct driving candidate (+ walking from multi mode)
      const parkingTrips = response.trips.filter((t) => {
        const segs = t.trip.segments
        return (
          segs.length >= 2 &&
          segs[segs.length - 1].mode === 'walking' &&
          segs.some((s) => s.mode === 'driving')
        )
      })
      expect(parkingTrips.length).toBe(0)
    })

    test('parking trip includes parking cost when fee=yes', async () => {
      mockSearchByCategory.mockImplementation(async () => [mockParking[0]]) // fee=yes
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(300, 180))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      const parkingTrip = response.trips.find((t) => {
        const segs = t.trip.segments
        return (
          segs.length >= 2 &&
          segs[segs.length - 1].mode === 'walking' &&
          segs.some((s) => s.mode === 'driving')
        )
      })

      if (parkingTrip) {
        const driveSeg = parkingTrip.trip.segments.find((s) => s.mode === 'driving')!
        expect(driveSeg.details?.vehicleDetails?.parkingCost).toBeDefined()
        expect(driveSeg.details!.vehicleDetails!.parkingCost!.value).toBeGreaterThan(0)
      }
    })

    test('handles parking search failure gracefully', async () => {
      mockSearchByCategory.mockImplementation(async () => {
        throw new Error('Overpass timeout')
      })
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(400, 240))

      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'driving',
        routingPreferences: { useKnownParkingLocations: true },
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })

      // Should still return direct driving candidates
      expect(response.trips.length).toBeGreaterThanOrEqual(1)
    })
  })
})

// ── Validation ──────────────────────────────────────────────────────────────

describe('TripService — walk route deduplication', () => {
  /** Two itineraries on different lines that share the same access/egress walks. */
  function makeSharedWalkItineraries() {
    const a = makeTransitItinerary()
    const b = makeTransitItinerary()
    b.legs[1] = { ...b.legs[1], routeId: 'route-7y', routeShortName: '7Y' }
    return [a, b]
  }

  test('routes each distinct walk once across itineraries', async () => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: makeSharedWalkItineraries(),
      metadata: { searchWindow: 3600 },
    }))
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(250, 200))

    await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    // Four walk legs (access + egress on each itinerary), two distinct routes.
    const walkCalls = mockGetRoute.mock.calls.filter(
      ([, profile]: any[]) => profile === 'pedestrian',
    )
    const distinct = new Set(walkCalls.map(([pts]: any[]) => JSON.stringify(pts)))
    expect(distinct.size).toBe(2)
    expect(walkCalls.length).toBe(distinct.size)
  })

  test('a failed walk route is not cached', async () => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary()],
      metadata: { searchWindow: 3600 },
    }))
    // Every walk route fails for the whole of the first plan. Failing only the
    // first call no longer proves anything: a plan enriches enough legs that
    // the same key is asked for again within it, succeeds, and is cached — so
    // the second plan legitimately has nothing left to fetch.
    let failing = true
    mockGetRoute.mockImplementation(async () => {
      if (failing) throw new Error('routing unavailable')
      return makeBasicWalkRoute(250, 200)
    })

    const req = {
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'transit' as const,
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    }
    await tripService.planTrip(req)
    const afterFirst = mockGetRoute.mock.calls.length
    expect(afterFirst).toBeGreaterThan(0)

    failing = false
    await tripService.planTrip({ ...req, requestId: 'second' })
    expect(mockGetRoute.mock.calls.length).toBeGreaterThan(afterFirst)
  })
})

describe('TripService — fare gate delay', () => {
  test('subway entrance adds fare validation time to access and egress walks', async () => {
    // Walk → subway → walk. Station-based transit triggers entrance
    // snapping; the snapped entrance is fare-controlled (subway_entrance),
    // so both the access and egress walks absorb the +10s gate delay.
    mockGetNearestEntrance.mockImplementation(async () => ({
      osmId: 'n1', name: 'Entrance A', description: null, wheelchair: 'yes',
      level: '0', accessType: 'subway_entrance',
      lat: 35.2101, lon: -80.8501, distanceM: 20,
    }) as any)
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Origin', lat: 35.2094, lng: -80.8605 },
            to: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'stop-a' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:05:00Z',
            duration: 300, distance: 250,
          },
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'stop-a' },
            to: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            startTime: '2026-01-15T08:05:00Z', endTime: '2026-01-15T08:25:00Z',
            duration: 1200, distance: 5000,
            routeShortName: '1', headsign: 'Uptown',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            to: { name: 'Destination', lat: 35.2304, lng: -80.8433 },
            startTime: '2026-01-15T08:25:00Z', endTime: '2026-01-15T08:30:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)

    try {
      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T07:50:00Z',
      })
      expect(response.trips.length).toBeGreaterThan(0)
      const segs = response.trips[0].trip.segments
      const access = segs[0]
      const egress = segs[segs.length - 1]

      // GraphHopper mock walks take 360s; gate adds 10s of movement.
      // Access walk is departure-anchored with a 2-min buffer:
      // duration = 360 + 10 + 120 buffer = 490s, of which 120s is wait.
      expect(access.duration).toBe(490)
      expect(access.waitSeconds).toBe(120)
      // Egress extends from arrival: walk + gate.
      expect(egress.duration).toBe(370)
    } finally {
      mockGetNearestEntrance.mockImplementation(async () => null)
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 0 },
      }) as any)
    }
  })
})

describe('TripService — entrance cache', () => {
  test('retries a lookup that found nothing instead of caching it', async () => {
    const found = { osmId: 'n9', lat: 40.1, lon: -73.1, accessType: 'subway_entrance' }
    let calls = 0
    mockGetNearestEntrance.mockImplementation(async () => (++calls === 1 ? null : found) as any)
    try {
      const lookup = () => (tripService as any).cachedNearestEntrance(40.1, -73.1, 150)
      expect(await lookup()).toBeNull()
      expect(await lookup()).toEqual(found)
      expect(await lookup()).toEqual(found)
      expect(calls).toBe(2)
    } finally {
      mockGetNearestEntrance.mockImplementation(async () => null)
    }
  })
})

describe('TripService — destination-signed entrances', () => {
  // The ride runs north from Stop A to Stop B; one side of Stop B is signed
  // for a place to the south, the other for a place to the north.
  const SOUTH = { lat: 35.1, lng: -80.85 }
  const NORTH = { lat: 35.35, lng: -80.84 }
  const entrance = (osmId: string, description: string, distanceM: number) => ({
    osmId, name: null, description, wheelchair: null, level: '0',
    accessType: 'subway_entrance', lat: 35.2251, lon: -80.8451, distanceM,
  })
  const toSouth = entrance('n1', '1 trains to Southpark', 10)
  const toNorth = entrance('n2', '1 trains to Northlake', 30)
  const place = (center: { lat: number; lng: number }) => ({ geometry: { value: { center } } })

  const planNorthboundRide = async () => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'stop-a' },
            to: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:20:00Z',
            duration: 1200, distance: 5000, routeShortName: '1', headsign: 'Northlake',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            to: { name: 'Destination', lat: 35.2304, lng: -80.8433 },
            startTime: '2026-01-15T08:20:00Z', endTime: '2026-01-15T08:25:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)
    const response = await tripService.planTrip({
      waypoints: [{ location: { lat: 35.21, lng: -80.85 }, type: 'origin' }, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T07:55:00Z',
    })
    const ride = response.trips.find((t: any) => t.trip.segments.some((x: any) => x.mode === 'transit'))
    return ride?.trip.segments.at(-1)?.stationEntrance
  }

  test('alights through the entrance signed for where the train is heading', async () => {
    mockGetNearestEntrance.mockImplementation(async () => toSouth as any)
    mockSearchByCategory.mockImplementation(async (preset: string) =>
      preset === 'railway/subway_entrance'
        ? [toSouth, toNorth].map((e) => ({
            id: e.osmId, name: { value: e.name }, tags: { description: e.description },
            geometry: { value: { center: { lat: e.lat, lng: e.lon } } },
          }))
        : [])
    mockForwardGeocode.mockImplementation(async (q: string) => ({
      results: [place(q === 'Southpark' ? SOUTH : NORTH)],
      integrationId: 'barrelman',
    }))

    expect((await planNorthboundRide())?.description).toBe('1 trains to Northlake')
  })

  test('keeps the nearest entrance when its destination cannot be found', async () => {
    mockGetNearestEntrance.mockImplementation(async () => toSouth as any)

    expect((await planNorthboundRide())?.description).toBe('1 trains to Southpark')
  })
})

describe('TripService — entry- and exit-only entrances', () => {
  const entrance = (osmId: string, name: string, distanceM: number, flags: object) => ({
    osmId, name, description: null, wheelchair: null, level: '0', accessType: 'subway_entrance',
    lat: 35.2251, lon: -80.8451, distanceM, cornerLabel: `${name} · NE corner`, ...flags,
  })

  function mockExitRide() {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'stop-a' },
            to: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:20:00Z',
            duration: 1200, distance: 5000, routeShortName: '1', headsign: 'Northlake',
            directionLabel: 'Uptown',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            to: { name: 'Destination', lat: 35.2304, lng: -80.8433 },
            startTime: '2026-01-15T08:20:00Z', endTime: '2026-01-15T08:25:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)
  }

  async function rideSegments() {
    mockExitRide()
    const response = await tripService.planTrip({
      waypoints: [{ location: { lat: 35.21, lng: -80.85 }, type: 'origin' }, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T07:55:00Z',
    })
    return response.trips.find((t: any) => t.trip.segments.some((x: any) => x.mode === 'transit'))!.trip.segments
  }

  const bothWays = () => [
    entrance('n1', 'Entry Only', 5, { entryAllowed: true, exitAllowed: false }),
    entrance('n2', 'Both Ways', 40, { entryAllowed: null, exitAllowed: null }),
  ] as any

  test('never leaves a station by an entry-only entrance', async () => {
    mockFindEntrances.mockImplementation(async () => bothWays())
    try {
      const segments = await rideSegments()
      expect(segments.at(-1)?.stationEntrance).toMatchObject({ role: 'exit', name: 'Both Ways', cornerLabel: 'Both Ways · NE corner' })
      expect(segments.find((x: any) => x.mode === 'transit')?.details?.transitDetails?.directionLabel).toBe('Uptown')
    } finally {
      mockFindEntrances.mockImplementation(async () => null)
    }
  })

  test('retries an entrance listing that failed on an earlier plan', async () => {
    mockFindEntrances.mockImplementation(async () => null)
    await rideSegments()

    mockFindEntrances.mockImplementation(async () => bothWays())
    try {
      expect((await rideSegments()).at(-1)?.stationEntrance).toMatchObject({ name: 'Both Ways' })
    } finally {
      mockFindEntrances.mockImplementation(async () => null)
    }
  })
})

describe('TripService — station guidance from barrelman', () => {
  const walk = {
    source: 'graph', estimate: false, seconds: 70, uncertaintyS: 10, metres: 60, levels: 1,
    from: { id: 'p1', kind: 'platform', name: null, lat: 35.225, lng: -80.845, level: -1 },
    to: { id: 'node/7', kind: 'entrance', name: null, lat: 35.2262, lng: -80.8446, level: 0 },
  }
  const exit = {
    id: 'node/7', name: null, ref: null, cornerLabel: 'Trade Street & Tryon Street · SW corner',
    lat: 35.2262, lng: -80.8446, streetSeconds: 120, stationSeconds: 70, totalSeconds: 190, walk,
  }
  const boardingPosition = { section: 'back', fraction: 0.1, savesSeconds: 90, toward: 'exit', landmark: exit.cornerLabel }

  test('leaves by the exit barrelman chose and carries its guidance', async () => {
    mockFindEntrances.mockClear()
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'stop-a' },
            to: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:20:00Z',
            duration: 1200, distance: 5000, routeShortName: '1', headsign: 'Northlake',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
            exit, boardingPosition,
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Stop B', lat: 35.225, lng: -80.845, stopId: 'stop-b' },
            to: { name: 'Destination', lat: 35.2304, lng: -80.8433 },
            startTime: '2026-01-15T08:20:00Z', endTime: '2026-01-15T08:25:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)
    const response = await tripService.planTrip({
      waypoints: [{ location: { lat: 35.21, lng: -80.85 }, type: 'origin' }, CHARLOTTE_DEST],
      selectedMode: 'transit',
      preferredDepartureTime: '2026-01-15T07:55:00Z',
    })
    const segments = response.trips.find((t: any) => t.trip.segments.some((x: any) => x.mode === 'transit'))!.trip.segments
    const egress = segments.at(-1)!
    expect(egress.start.location).toEqual({ lat: 35.2262, lng: -80.8446 })
    expect(egress.stationEntrance).toMatchObject({ role: 'exit', cornerLabel: exit.cornerLabel })
    const details = segments.find((x: any) => x.mode === 'transit')?.details?.transitDetails
    expect(details?.exit).toEqual(exit as any)
    expect(details?.boardingPosition).toEqual(boardingPosition as any)
    expect(mockFindEntrances).not.toHaveBeenCalled()
  })
})

describe('TripService — in-station transfers', () => {
  test('transfer walk between two subway legs keeps MOTIS path: no entrance snap, wait stretched', async () => {
    mockGetNearestEntrance.mockClear()
    mockGetNearestEntrance.mockImplementation(async () => ({
      osmId: 'n1', name: 'Entrance A', description: null, wheelchair: null,
      level: '0', accessType: 'subway_entrance',
      lat: 35.2101, lon: -80.8501, distanceM: 20,
    }) as any)
    const subway = (from: string, to: string, dep: string, arr: string, line: string) => ({
      mode: 'SUBWAY', transitLeg: true,
      from: { name: from, lat: 35.21, lng: -80.85, stopId: from },
      to: { name: to, lat: 35.225, lng: -80.845, stopId: to },
      startTime: dep, endTime: arr, duration: 600, distance: 4000,
      routeShortName: line, headsign: 'Uptown',
      geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
    })
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Origin', lat: 35.2094, lng: -80.8605 },
            to: { name: 'Stop R', lat: 35.21, lng: -80.85, stopId: 'R' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:05:00Z',
            duration: 300, distance: 250,
          },
          subway('R', 'TSQ-R', '2026-01-15T08:05:00Z', '2026-01-15T08:15:00Z', 'R'),
          {
            // In-station transfer: R platform → 1 platform, 2 min underground
            mode: 'WALK', transitLeg: false,
            from: { name: 'TSQ-R', lat: 35.225, lng: -80.845, stopId: 'TSQ-R' },
            to: { name: 'TSQ-1', lat: 35.2255, lng: -80.8445, stopId: 'TSQ-1' },
            startTime: '2026-01-15T08:15:00Z', endTime: '2026-01-15T08:17:00Z',
            duration: 120, distance: 140,
            geometry: { type: 'LineString', coordinates: [[-80.845, 35.225], [-80.8445, 35.2255]] },
          },
          subway('TSQ-1', '79 St', '2026-01-15T08:20:00Z', '2026-01-15T08:28:00Z', '1'),
          {
            mode: 'WALK', transitLeg: false,
            from: { name: '79 St', lat: 35.225, lng: -80.845, stopId: '79' },
            to: { name: 'Destination', lat: 35.2304, lng: -80.8433 },
            startTime: '2026-01-15T08:28:00Z', endTime: '2026-01-15T08:33:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)

    try {
      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T07:50:00Z',
      })
      const segs = response.trips[0].trip.segments
      const transfer = segs.find(
        (s: any, i: number) =>
          s.mode === 'walking' && i > 0 && i < segs.length - 1,
      ) as any

      // Wait stretched to the 1 train's departure: 120s moving + 180s wait
      expect(transfer.duration).toBe(300)
      expect(transfer.waitSeconds).toBe(180)
      // Entrance snapping ran only for the street-side boundary walks —
      // never for the underground transfer (2 calls, not 4).
      expect(mockGetNearestEntrance.mock.calls.length).toBe(2)
    } finally {
      mockGetNearestEntrance.mockImplementation(async () => null)
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 0 },
      }) as any)
    }
  })

  test('an unshaped in-station transfer is drawn platform to platform', async () => {
    const subway = (from: string, to: string, dep: string, arr: string, line: string, a: number[], b: number[]) => ({
      mode: 'SUBWAY', transitLeg: true,
      from: { name: from, lat: a[0], lng: a[1], stopId: from },
      to: { name: to, lat: b[0], lng: b[1], stopId: to },
      startTime: dep, endTime: arr, duration: 600, distance: 4000,
      routeShortName: line, headsign: 'Uptown',
      geometry: { type: 'LineString', coordinates: [[a[1], a[0]], [b[1], b[0]]] },
    })
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          subway('L', 'USQ-L', '2026-01-15T08:05:00Z', '2026-01-15T08:15:00Z', 'L', [35.21, -80.85], [35.225, -80.845]),
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'USQ-L', lat: 35.225, lng: -80.845, stopId: 'USQ-L' },
            to: { name: 'USQ-4', lat: 35.2251, lng: -80.8441, stopId: 'USQ-4' },
            startTime: '2026-01-15T08:15:00Z', endTime: '2026-01-15T08:17:00Z',
            duration: 120, distance: 93,
          },
          subway('USQ-4', 'Bowling Green', '2026-01-15T08:20:00Z', '2026-01-15T08:28:00Z', '4', [35.2251, -80.8441], [35.2304, -80.8433]),
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)

    try {
      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T07:50:00Z',
      })
      const segs = response.trips[0].trip.segments as any[]
      const transfer = segs.find((s, i) => s.mode === 'walking' && segs[i - 1]?.mode === 'transit' && segs[i + 1]?.mode === 'transit')
      expect(transfer.geometry).toEqual([
        { lat: 35.225, lng: -80.845 },
        { lat: 35.2251, lng: -80.8441 },
      ])
    } finally {
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 0 },
      }) as any)
    }
  })

  test('far transit→walk→transit gap is street-routed, not kept as a 0m footpath', async () => {
    // MOTIS emits a zero-geometry footpath between two *different* stations
    // ~500m apart (e.g. shuttle Franklin Av → express stop Nostrand Av).
    // That is a real street walk and must be snapped + GraphHopper-routed.
    mockGetNearestEntrance.mockClear()
    mockGetNearestEntrance.mockImplementation(async () => ({
      osmId: 'n1', name: 'Entrance', description: null, wheelchair: null,
      level: '0', accessType: 'subway_entrance',
      lat: 35.225, lon: -80.845, distanceM: 20,
    }) as any)
    // GraphHopper returns a 500m routed walk (default shape).
    mockGetRoute.mockImplementation(async () => ({
      routes: [{
        distance: 500, duration: 360,
        legs: [{
          distance: 500, duration: 360,
          geometry: { type: 'LineString', coordinates: [[-80.845, 35.225], [-80.8395, 35.225]] },
          instructions: [], totalElevationGain: 0, totalElevationLoss: 0,
          maxElevation: 0, minElevation: 0, edgeSegments: [],
        }],
      }],
    }) as any)
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Origin', lat: 35.2094, lng: -80.8605 },
            to: { name: 'Park Pl', lat: 35.21, lng: -80.85, stopId: 'S03' },
            startTime: '2026-01-15T08:00:00Z', endTime: '2026-01-15T08:05:00Z',
            duration: 300, distance: 250,
          },
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Park Pl', lat: 35.21, lng: -80.85, stopId: 'S03' },
            to: { name: 'Franklin Av', lat: 35.225, lng: -80.845, stopId: 'S01' },
            startTime: '2026-01-15T08:05:00Z', endTime: '2026-01-15T08:10:00Z',
            duration: 300, distance: 1000, routeShortName: 'S', headsign: 'Franklin Av',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.845, 35.225]] },
          },
          {
            // 0m footpath between two stations ~500m apart (Δlng 0.0055 at lat 35)
            mode: 'WALK', transitLeg: false,
            from: { name: 'Franklin Av', lat: 35.225, lng: -80.845, stopId: 'S01' },
            to: { name: 'Nostrand Av', lat: 35.225, lng: -80.8395, stopId: 'A46' },
            startTime: '2026-01-15T08:10:00Z', endTime: '2026-01-15T08:15:00Z',
            duration: 300, distance: 0,
          },
          {
            mode: 'SUBWAY', transitLeg: true,
            from: { name: 'Nostrand Av', lat: 35.225, lng: -80.8395, stopId: 'A46' },
            to: { name: 'Broadway Jct', lat: 35.24, lng: -80.83, stopId: 'A51' },
            startTime: '2026-01-15T08:18:00Z', endTime: '2026-01-15T08:24:00Z',
            duration: 360, distance: 3000, routeShortName: 'A', headsign: 'Far Rockaway',
            geometry: { type: 'LineString', coordinates: [[-80.8395, 35.225], [-80.83, 35.24]] },
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Broadway Jct', lat: 35.24, lng: -80.83, stopId: 'A51' },
            to: { name: 'Destination', lat: 35.2404, lng: -80.8283 },
            startTime: '2026-01-15T08:24:00Z', endTime: '2026-01-15T08:29:00Z',
            duration: 300, distance: 250,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)

    try {
      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T07:50:00Z',
      })
      const segs = response.trips[0].trip.segments
      const transfer = segs.find(
        (s: any, i: number) =>
          s.mode === 'walking' &&
          i > 0 && i < segs.length - 1 &&
          segs[i - 1].mode === 'transit' && segs[i + 1].mode === 'transit',
      ) as any

      // Street-routed via GraphHopper (mock returns distance 500), not the
      // 0m MOTIS footpath — the rider sees an honest walk with geometry.
      expect(transfer.distance).toBe(500)
      expect(transfer.geometry).toBeTruthy()
    } finally {
      mockGetNearestEntrance.mockImplementation(async () => null)
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 0 },
      }) as any)
    }
  })

  test('a transit option collapsed to a walk leaves at the requested departure, not the deferred bus time', async () => {
    // A short bus that walking beats gets collapsed to a single walk. The
    // itinerary is deferred (bus departs 08:30, 30 min after the requested
    // 08:00) — the resulting walk must start at 08:00, not inherit 08:30.
    mockGetRoute.mockImplementation(async () => ({
      routes: [{
        distance: 300, duration: 280,
        legs: [{
          distance: 300, duration: 280,
          geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.848, 35.212]] },
          instructions: [], totalElevationGain: 0, totalElevationLoss: 0,
          maxElevation: 0, minElevation: 0, edgeSegments: [],
        }],
      }],
    }) as any)
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [makeTransitItinerary({
        legs: [
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Origin', lat: 35.2094, lng: -80.8605 },
            to: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'a' },
            startTime: '2026-01-15T08:30:00Z', endTime: '2026-01-15T08:31:00Z',
            duration: 60, distance: 80,
          },
          {
            // 2-min bus over ~300m — walking beats it → collapsed away.
            mode: 'BUS', transitLeg: true,
            from: { name: 'Stop A', lat: 35.21, lng: -80.85, stopId: 'a' },
            to: { name: 'Stop B', lat: 35.212, lng: -80.848, stopId: 'b' },
            startTime: '2026-01-15T08:33:00Z', endTime: '2026-01-15T08:35:00Z',
            duration: 120, distance: 300, routeShortName: '9', headsign: 'X',
            geometry: { type: 'LineString', coordinates: [[-80.85, 35.21], [-80.848, 35.212]] },
          },
          {
            mode: 'WALK', transitLeg: false,
            from: { name: 'Stop B', lat: 35.212, lng: -80.848, stopId: 'b' },
            to: { name: 'Destination', lat: 35.2127, lng: -80.8475 },
            startTime: '2026-01-15T08:35:00Z', endTime: '2026-01-15T08:36:00Z',
            duration: 60, distance: 70,
          },
        ],
      })],
      metadata: { searchWindow: 7200 },
    }) as any)

    try {
      const response = await tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
        selectedMode: 'transit',
        preferredDepartureTime: '2026-01-15T08:00:00Z',
      })
      const walkTrip = response.trips.find(
        (t) => t.trip.segments.every((s: any) => s.mode === 'walking'),
      )
      expect(walkTrip).toBeDefined()
      // Leaves at the requested 08:00, not the collapsed bus's 08:30.
      expect(walkTrip!.trip.segments[0].startTime).toBe('2026-01-15T08:00:00.000Z')
    } finally {
      mockGetIntermodalRoute.mockImplementation(async () => ({
        itineraries: [],
        metadata: { searchWindow: 0 },
      }) as any)
    }
  })
})

describe('TripService — segment planners', () => {
  const baseState = {
    currentTime: '2026-01-15T08:00:00Z',
    currentLocation: CHARLOTTE_ORIGIN.location,
    currentMode: 'walking' as const,
  }

  describe('planWalkingSegment', () => {
    test('returns segment with mode walking', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

      const result = await (tripService as any).planWalkingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).not.toBeNull()
      expect(result.segment.mode).toBe('walking')
      expect(result.segment.co2).toBe(0)
      expect(result.state.currentMode).toBe('walking')
    })

    test('skips walks under 60s duration', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(30, 45))

      const result = await (tripService as any).planWalkingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).toBeNull()
    })

    test('returns null on routing error', async () => {
      mockGetRoute.mockImplementation(async () => {
        throw new Error('Network timeout')
      })

      const result = await (tripService as any).planWalkingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).toBeNull()
    })

    test('returns null when no routes found', async () => {
      mockGetRoute.mockImplementation(async () => ({ routes: [] }))

      const result = await (tripService as any).planWalkingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).toBeNull()
    })

    test('calculates endTime from startTime + duration', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 600))

      const result = await (tripService as any).planWalkingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      const start = new Date(result.segment.startTime).getTime()
      const end = new Date(result.segment.endTime).getTime()
      expect(end - start).toBe(600 * 1000)
    })
  })

  describe('planDirectBike', () => {
    test('returns biking segment with co2: 0', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(3000, 900))

      const result = await (tripService as any).planDirectBike(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).not.toBeNull()
      expect(result.segment.mode).toBe('biking')
      expect(result.segment.co2).toBe(0)
      expect(result.state.currentMode).toBe('biking')
    })

    test('returns null when route has no results', async () => {
      mockGetRoute.mockImplementation(async () => ({ routes: [] }))

      const result = await (tripService as any).planDirectBike(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).toBeNull()
    })

    test('returns null on routing error', async () => {
      mockGetRoute.mockImplementation(async () => {
        throw new Error('Bicycle profile not available')
      })

      const result = await (tripService as any).planDirectBike(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
      )
      expect(result).toBeNull()
    })

    test('uses bicycle profile for routing', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(3000, 900))

      await (tripService as any).planDirectBike(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
        {},
      )
      const calls = mockGetRoute.mock.calls
      const lastCall = calls[calls.length - 1]
      expect(lastCall[1]).toBe('bicycle')
    })
  })

  describe('planDrivingSegment', () => {
    test('direct drive when no car vehicle provided', async () => {
      mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(5000, 600))

      const result = await (tripService as any).planDrivingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
        [], // no vehicles
        {},
      )
      expect(result).not.toBeNull()
      expect(result.segment.mode).toBe('driving')
    })

    test('walk-to-car + drive when car is far from origin', async () => {
      const farCar = {
        id: 'car-1',
        type: 'car',
        location: { lat: 35.22, lng: -80.85 },
      }
      // First call: walk to car. Second call: drive to dest.
      let callCount = 0
      mockGetRoute.mockImplementation(async () => {
        callCount++
        if (callCount === 1) return makeBasicWalkRoute(300, 240) // walk
        return makeBasicWalkRoute(5000, 600) // drive
      })

      const result = await (tripService as any).planDrivingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
        [farCar],
        { useKnownVehicleLocations: true },
      )
      expect(result).not.toBeNull()
      // Should have multimodal segments: walk + drive
      expect(result.multimodalSegments).toBeDefined()
      expect(result.multimodalSegments.length).toBe(2)
      expect(result.multimodalSegments[0].mode).toBe('walking')
      expect(result.multimodalSegments[1].mode).toBe('driving')
    })

    test('returns null on routing error', async () => {
      mockGetRoute.mockImplementation(async () => {
        throw new Error('Route not found')
      })

      const result = await (tripService as any).planDrivingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
        [],
        {},
      )
      expect(result).toBeNull()
    })

    test('resulting state tracks parked vehicle', async () => {
      const car = {
        id: 'car-1',
        type: 'car',
        location: { lat: 35.22, lng: -80.85 },
      }
      let callCount = 0
      mockGetRoute.mockImplementation(async () => {
        callCount++
        if (callCount === 1) return makeBasicWalkRoute(300, 240)
        return makeBasicWalkRoute(5000, 600)
      })

      const result = await (tripService as any).planDrivingSegment(
        CHARLOTTE_ORIGIN,
        CHARLOTTE_DEST,
        baseState,
        [car],
        { useKnownVehicleLocations: true },
      )
      expect(result).not.toBeNull()
    })
  })
})

// ── Multi-stop trips ────────────────────────────────────────────────────────

describe('TripService — multi-stop trips', () => {
  test('3-stop walking trip produces 2 legs', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

    const response = await tripService.planTrip({
      waypoints: [
        CHARLOTTE_ORIGIN,
        {
          location: { lat: 35.22, lng: -80.85 },
          type: 'via',
          label: 'Midpoint',
        },
        CHARLOTTE_DEST,
      ],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    const walkTrip = response.trips.find((t) =>
      t.trip.segments.every((s) => s.mode === 'walking'),
    )
    expect(walkTrip).toBeDefined()
    // 2 legs: origin→mid, mid→dest
    expect(walkTrip!.trip.segments.length).toBe(2)
  })

  test('4-stop driving trip produces 3 legs', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(5000, 600))

    const response = await tripService.planTrip({
      waypoints: [
        CHARLOTTE_ORIGIN,
        { location: { lat: 35.22, lng: -80.85 }, type: 'via' },
        { location: { lat: 35.23, lng: -80.84 }, type: 'via' },
        CHARLOTTE_DEST,
      ],
      selectedMode: 'driving',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    const driveTrip = response.trips.find((t) =>
      t.trip.segments.some((s) => s.mode === 'driving'),
    )
    expect(driveTrip).toBeDefined()
    // Should have 3 driving legs
    const drivingSegs = driveTrip!.trip.segments.filter(
      (s) => s.mode === 'driving',
    )
    expect(drivingSegs.length).toBe(3)
  })

  test('segment times are sequential (no overlaps)', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

    const response = await tripService.planTrip({
      waypoints: [
        CHARLOTTE_ORIGIN,
        { location: { lat: 35.22, lng: -80.85 }, type: 'via' },
        CHARLOTTE_DEST,
      ],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    const trip = response.trips[0]?.trip
    if (trip && trip.segments.length >= 2) {
      for (let i = 1; i < trip.segments.length; i++) {
        const prevEnd = new Date(trip.segments[i - 1].endTime).getTime()
        const nextStart = new Date(trip.segments[i].startTime).getTime()
        expect(nextStart).toBeGreaterThanOrEqual(prevEnd)
      }
    }
  })
})

// ── planTrip error handling ─────────────────────────────────────────────────

describe('TripService — planTrip error handling', () => {
  test('all routing fails returns empty trips array', async () => {
    mockGetRoute.mockImplementation(async () => {
      throw new Error('All routing engines down')
    })

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    expect(response.trips).toEqual([])
  })

  test('individual mode failure does not block other modes', async () => {
    let callCount = 0
    mockGetRoute.mockImplementation(async (_pts: any, profile: string) => {
      callCount++
      if (profile === 'pedestrian') throw new Error('Walking engine down')
      return makeBasicWalkRoute(5000, 600)
    })

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'driving',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    // Walking failed but driving should still work
    const hasDriving = response.trips.some((t) =>
      t.trip.segments.some((s) => s.mode === 'driving'),
    )
    expect(hasDriving).toBe(true)
  })

  test('invalid waypoints throw before any routing', async () => {
    await expect(
      tripService.planTrip({
        waypoints: [CHARLOTTE_ORIGIN],
        selectedMode: 'walking',
      }),
    ).rejects.toThrow('at least 2 waypoints')

    // No routing calls should have been made
    expect(mockGetRoute).not.toHaveBeenCalled()
  })

  test('metadata includes processing time', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(500, 360))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    expect(response.metadata.processingTime).toBeGreaterThanOrEqual(0)
    expect(response.metadata.totalCandidatesGenerated).toBeGreaterThanOrEqual(0)
  })
})

// ── Mode generation edge cases ──────────────────────────────────────────────

describe('TripService — mode generation edge cases', () => {
  test('biking mode generates walking + biking', () => {
    const modes = modesToGenerate('biking')
    expect(modes).toContain('biking')
    expect(modes).toContain('walking')
    expect(modes).not.toContain('driving')
    expect(modes).not.toContain('transit')
  })

  test('driving mode generates walking + driving', () => {
    const modes = modesToGenerate('driving')
    expect(modes).toContain('driving')
    expect(modes).toContain('walking')
    expect(modes).not.toContain('biking')
    expect(modes).not.toContain('transit')
  })
})


describe('TripService — multi-stop journeys', () => {
  const MIDPOINT = {
    location: { lat: 35.22, lng: -80.85 },
    type: 'via' as const,
    label: 'Midpoint',
  }

  const multiStop = (overrides: Record<string, any> = {}) =>
    tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, MIDPOINT, CHARLOTTE_DEST],
      preferredDepartureTime: '2026-01-15T08:00:00Z',
      ...overrides,
    } as any)

  const modesOf = (candidate: any) =>
    candidate.trip.segments.map((s: any) => s.mode)

  test('every journey reaches the final stop', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const response = await multiStop({ selectedMode: 'multi' })

    expect(response.trips.length).toBeGreaterThan(0)
    for (const candidate of response.trips) {
      const legs = new Set(candidate.trip.segments.map((s: any) => s.legIndex))
      expect([...legs].sort()).toEqual([0, 1])
    }
  })

  test('a journey is renumbered end to end', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const chain = (await multiStop({ selectedMode: 'walking' })).trips[0].trip

    expect(chain.segments.map((s) => s.segmentIndex)).toEqual([0, 1])
    expect(chain.segments.map((s) => s.legIndex)).toEqual([0, 1])
  })

  test('a walking journey walks the whole way', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const response = await multiStop({ selectedMode: 'walking' })

    expect(modesOf(response.trips[0])).toEqual(['walking', 'walking'])
  })

  test('a journey that starts by driving keeps the car for the next stop', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(9000, 900))

    const response = await multiStop({ selectedMode: 'driving' })
    const driving = response.trips.find((t) => modesOf(t).includes('driving'))

    expect(driving).toBeDefined()
    // Both legs driven — the car cannot be left at the midpoint and walked away from.
    expect(modesOf(driving)).toEqual(['driving', 'driving'])
  })

  test('a car parked near a stop is walked back to for the next leg', async () => {
    const lot = { lat: 35.2205, lng: -80.8505 }
    mockSearchByCategory.mockImplementation(async () => [
      { geometry: { value: { center: lot } }, name: { value: 'Midpoint Deck' }, tags: {} },
    ])
    mockGetRoute.mockImplementation(async (_points: any, profile: string) =>
      profile === 'auto' ? makeBasicWalkRoute(9000, 600) : makeBasicWalkRoute(300, 240))

    const response = await multiStop({
      selectedMode: 'driving',
      routingPreferences: { useKnownParkingLocations: true },
    })
    const parked = response.trips.find((t) => t.trip.segments[0].end.label === 'Midpoint Deck')!
    const secondLeg = parked.trip.segments.filter((s) => s.legIndex === 1)

    expect(secondLeg.map((s) => s.mode)).toEqual(['walking', 'driving', 'walking'])
    expect(secondLeg[0].end.location).toEqual(lot)
    expect(secondLeg[1].start.location).toEqual(lot)
  })

  test('a car driven to a stop is not walked back to where it started', async () => {
    mockGetRoute.mockImplementation(async (_points: any, profile: string) =>
      profile === 'auto' ? makeBasicWalkRoute(9000, 600) : makeBasicWalkRoute(100, 80))
    const car = { id: 'car-1', type: 'car', location: CHARLOTTE_ORIGIN.location }

    const response = await multiStop({ selectedMode: 'driving', availableVehicles: [car] })
    const driving = response.trips.find((t) => modesOf(t).includes('driving'))!

    expect(driving.trip.segments.filter((s) => s.legIndex === 1).map((s) => s.mode))
      .toEqual(['driving'])
  })

  test('each leg departs when the one before it arrives', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const [first, second] = (await multiStop({ selectedMode: 'walking' }))
      .trips[0].trip.segments

    expect(new Date(second.startTime).getTime()).toBeGreaterThanOrEqual(
      new Date(first.endTime).getTime(),
    )
  })

  test('dwell time at a stop pushes the next leg later', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, { ...MIDPOINT, dwellTime: 30 }, CHARLOTTE_DEST],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    const [first, second] = response.trips[0].trip.segments
    const gap =
      (new Date(second.startTime).getTime() - new Date(first.endTime).getTime()) / 60000
    expect(gap).toBeGreaterThanOrEqual(30)
  })

  test('journeys are distinct strategies rather than repeats of one', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(4000, 900))

    const response = await multiStop({ selectedMode: 'multi' })
    const shapes = response.trips.map((t) => modesOf(t).join('>'))

    expect(new Set(shapes).size).toBe(shapes.length)
  })

  test('a two-stop request is planned as one leg, not a chain', async () => {
    mockGetRoute.mockImplementation(async () => makeBasicWalkRoute(1200, 900))

    const response = await tripService.planTrip({
      waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
      selectedMode: 'walking',
      preferredDepartureTime: '2026-01-15T08:00:00Z',
    })

    expect(response.trips[0].trip.segments.every((s) => (s.legIndex ?? 0) === 0)).toBe(true)
  })
})

describe('TripService — departure profiles', () => {
  const at = (min: number) => new Date(Date.parse('2026-01-15T08:00:00Z') + min * 60_000).toISOString()
  const place = (name: string, stopId?: string) => ({ name, lat: 35.21, lng: -80.85, stopId })
  const walk = (from: number, to: number) => ({
    mode: 'WALK', transitLeg: false, from: place('w'), to: place('w'),
    startTime: at(from), endTime: at(to), duration: (to - from) * 60, distance: 200,
  })
  const bus = (route: string, stop: string, from: number, to: number) => ({
    mode: 'BUS', transitLeg: true, from: place(stop, `1_${stop}`), to: place(`${stop} end`, `1_${stop}-end`),
    startTime: at(from), endTime: at(to), duration: (to - from) * 60, distance: 3000,
    routeShortName: route, routeId: `1_${route}`, tripId: `${route}-${from}`, agencyName: 'CATS',
  })
  const itinerary = (legs: Record<string, any>[]) => ({
    duration: 0, startTime: at(0), endTime: legs[legs.length - 1].endTime, transfers: 0, legs,
  })
  const oneSeat = itinerary([walk(0, 5), bus('9X', 'a', 5, 25), walk(25, 30)])
  const tightTransfer = itinerary([walk(0, 3), bus('7', 'c', 3, 10), walk(10, 12), bus('8', 'd', 12, 24), walk(24, 28)])
  const boards: Record<string, Array<[string, number]>> = {
    a: [['9X', 5], ['9X', 20], ['9X', 35]],
    c: [['7', 3], ['7', 18]],
    d: [['8', 12], ['8', 42]],
  }

  const serveBoards = async ({ stopId }: { stopId: string }) => [{
    departures: (boards[stopId] ?? []).map(([route, min]) => ({
      tripId: `${route}-${min}`, route: { shortName: route }, departureTime: at(min),
    })),
  }]

  const plan = () => tripService.planTrip({
    waypoints: [CHARLOTTE_ORIGIN, CHARLOTTE_DEST],
    selectedMode: 'transit',
    sortPreference: 'shortest',
    preferredDepartureTime: at(0),
  })
  const firstRoute = (response: Awaited<ReturnType<typeof plan>>) =>
    response.trips[0].trip.segments.find((s) => s.mode === 'transit')?.details?.transitDetails?.route.shortName

  beforeEach(() => {
    mockGetIntermodalRoute.mockImplementation(async () => ({
      itineraries: [oneSeat, tightTransfer], metadata: { searchWindow: 3600 },
    }))
  })

  test('profiles each transit trip from its stop boards', async () => {
    mockGetStopDepartures.mockImplementation(serveBoards)
    const response = await plan()
    const trip = response.trips.find((c) => c.trip.segments.some((s) =>
      s.details?.transitDetails?.route.shortName === '9X'))!.trip
    const profile = trip.departureProfile!
    expect(profile.runs.map((r) => r.departAt)).toEqual([at(5), at(20), at(35)])
    expect(profile.runs[profile.plannedRunIndex].arriveAt).toBe(trip.segments[trip.segments.length - 1].endTime)
  })

  test('ranks a trip with a likely missed connection below a slower one-seat ride', async () => {
    expect(firstRoute(await plan())).toBe('7')
    mockGetStopDepartures.mockImplementation(serveBoards)
    tripService = new TripService()
    expect(firstRoute(await plan())).toBe('9X')
  })
})
