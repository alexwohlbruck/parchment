import { describe, test, expect } from 'bun:test'
import * as strategyModule from './strategy'
import * as shortlistModule from './shortlist'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { tripStrategy } = strategyModule as any
const { MAX_PER_MODE, filterQualityTrips, selectSharedRides } = shortlistModule as any

describe('selectSharedRides', () => {
  function sharedTrip(
    provider: string,
    accessWalkSec: number,
    rideSec: number,
    egressWalkSec = 60,
    vehicleType = 'bike',
  ) {
    const segments = [
      { mode: 'walking', duration: accessWalkSec },
      {
        mode: 'cycling',
        duration: rideSec,
        ownership: 'shared',
        details: { sharedMobilityDetails: { provider, vehicleType } },
      },
      { mode: 'walking', duration: egressWalkSec },
    ]
    return {
      segments: segments as any,
      tripStats: {
        totalDuration: accessWalkSec + rideSec + egressWalkSec,
        totalDistance: 3000,
      },
    }
  }

  test('keeps only the least-walking ride per operator', () => {
    // Same system, two dock pairings: 2-min walk vs 9-min walk to the bike.
    // The far dock is slower overall — the near dock must win.
    const near = sharedTrip('Citi Bike', 120, 900)
    const far = sharedTrip('Citi Bike', 540, 840)
    const kept = selectSharedRides([far, near])
    expect(kept).toHaveLength(1)
    expect(kept[0]).toBe(near)
  })

  test('a farther dock wins only when it actually saves time', () => {
    // Near dock: 2-min walk, 22-min total. Far dock on the way to the
    // destination: 6-min walk but a shorter ride — 17-min total. Saving
    // 5 minutes (> 3-min threshold) justifies the longer walk.
    const near = sharedTrip('Citi Bike', 120, 1140)   // total 1320
    const far = sharedTrip('Citi Bike', 360, 600)     // total 1020
    const kept = selectSharedRides([near, far])
    expect(kept).toHaveLength(1)
    expect(kept[0]).toBe(far)
  })

  test('a marginal time saving does not displace the closest dock', () => {
    // Far dock saves only 2 minutes — under the 3-min trade threshold.
    // Walking past a perfectly good bike for 2 minutes isn't worth it.
    const near = sharedTrip('Citi Bike', 120, 1140)   // total 1320
    const far = sharedTrip('Citi Bike', 360, 780)     // total 1200
    const kept = selectSharedRides([near, far])
    expect(kept).toHaveLength(1)
    expect(kept[0]).toBe(near)
  })

  test('distinct operators each keep their best ride', () => {
    const citi = sharedTrip('Citi Bike', 300, 900)
    const citiFar = sharedTrip('Citi Bike', 600, 900)
    const veo = sharedTrip('Veo', 240, 1000)
    const kept = selectSharedRides([citi, citiFar, veo])
    expect(kept).toHaveLength(2)
    expect(kept).toContain(citi)
    expect(kept).toContain(veo)
  })

  test('bike and scooter from one operator are separate products', () => {
    const bike = sharedTrip('Lime', 120, 900, 60, 'bike')
    const scooter = sharedTrip('Lime', 180, 700, 60, 'scooter')
    const kept = selectSharedRides([bike, scooter])
    expect(kept).toHaveLength(2)
  })

  test('drops transit itineraries returned as a side effect', () => {
    const transitTrip = {
      segments: [
        { mode: 'walking', duration: 200 },
        { mode: 'transit', duration: 1000 },
        { mode: 'walking', duration: 200 },
      ] as any,
      tripStats: { totalDuration: 1400, totalDistance: 4000 },
    }
    const ride = sharedTrip('Citi Bike', 120, 900)
    const kept = selectSharedRides([transitTrip, ride])
    expect(kept).toHaveLength(1)
    expect(kept[0]).toBe(ride)
  })
})

// ── filterQualityTrips ──────────────────────────────────────────────────────

describe('filterQualityTrips', () => {
  const baseScore = {
    overall: 0.5,
    time: 0.5,
    cost: 0.5,
    comfort: 0.5,
    environmental: 0.5,
    safety: 0.5,
  }

  function makeCandidate(
    mode: string,
    totalDuration: number,
    endTime = '2026-01-15T08:10:00Z',
  ) {
    return {
      trip: {
        segments: [{ mode, duration: totalDuration, endTime }] as any,
        tripStats: {
          totalDuration,
          totalDistance: totalDuration * 2,
          totalTransfers: 0,
          totalWalkingDistance: mode === 'walking' ? totalDuration * 1.2 : 0,
        },
        earliestStartTime: '2026-01-15T08:00:00Z',
        latestEndTime: endTime,
        dataSources: [],
        generatedAt: '2026-01-15T08:00:00Z',
      } as any,
      score: { ...baseScore },
      rank: 0,
    }
  }

  function makeTransitCandidate(
    accessMode: string | null,
    totalDuration: number,
    endTime = '2026-01-15T08:30:00Z',
  ) {
    const segments: any[] = []
    if (accessMode && accessMode !== 'walking') {
      segments.push({ mode: 'walking', duration: 60, endTime: '2026-01-15T08:01:00Z' })
      segments.push({ mode: accessMode, duration: 300, endTime: '2026-01-15T08:06:00Z' })
    } else {
      segments.push({ mode: 'walking', duration: 300, endTime: '2026-01-15T08:05:00Z' })
    }
    segments.push({ mode: 'transit', duration: totalDuration - 600, endTime })
    segments.push({ mode: 'walking', duration: 300, endTime })
    return {
      trip: {
        segments,
        tripStats: {
          totalDuration,
          totalDistance: totalDuration * 2,
          totalTransfers: 0,
          totalWalkingDistance: 600,
        },
        earliestStartTime: '2026-01-15T08:00:00Z',
        latestEndTime: endTime,
        dataSources: [],
        generatedAt: '2026-01-15T08:00:00Z',
      } as any,
      score: { ...baseScore },
      rank: 0,
    }
  }

  test('returns all trips when ≤2 candidates', () => {
    const candidates = [makeCandidate('driving', 600)]
    const result = filterQualityTrips(candidates)
    expect(result.length).toBe(1)
  })

  test('keeps best-per-mode even when >4× slower than fastest', () => {
    const candidates = [
      makeCandidate('driving', 600),   // 10 min
      makeCandidate('biking', 4800),   // 80 min (8× driving, >60min floor)
      makeCandidate('walking', 12000), // 200 min (20× driving)
    ]
    const result = filterQualityTrips(candidates)
    const modes = result.map((c: any) => c.trip.segments[0].mode)
    expect(modes).toContain('driving')
    expect(modes).toContain('biking')
    expect(modes).toContain('walking')
    expect(result.length).toBe(3)
  })

  test('filters duplicate slow trips of same mode', () => {
    const candidates = [
      makeCandidate('driving', 600),
      makeCandidate('biking', 4800),  // best biking — kept
      makeCandidate('biking', 4900),  // second biking, also >4× — kept (under cap)
      makeCandidate('biking', 5100),  // third biking — exceeds MAX_PER_MODE
    ]
    const result = filterQualityTrips(candidates)
    const bikingTrips = result.filter(
      (c: any) => c.trip.segments[0].mode === 'biking',
    )
    // MAX_PER_MODE = 2
    expect(bikingTrips.length).toBeLessThanOrEqual(2)
  })

  test('per-mode cap limits to MAX_PER_MODE', () => {
    const candidates = [
      makeCandidate('driving', 600),
      makeCandidate('driving', 650),
      makeCandidate('driving', 900), // different enough (>5%) to not be deduplicated
      makeCandidate('walking', 2000),
    ]
    const result = filterQualityTrips(candidates)
    const drivingTrips = result.filter(
      (c: any) => c.trip.segments[0].mode === 'driving',
    )
    expect(drivingTrips.length).toBeLessThanOrEqual(2)
  })

  test('near-duplicate removal: same mode within 5% duration', () => {
    const candidates = [
      makeCandidate('driving', 600),
      makeCandidate('driving', 615), // 2.5% more — near duplicate
      makeCandidate('walking', 2000),
    ]
    const result = filterQualityTrips(candidates)
    const drivingTrips = result.filter(
      (c: any) => c.trip.segments[0].mode === 'driving',
    )
    expect(drivingTrips.length).toBe(1)
  })

  test('trips under quality floor are never filtered by ratio', () => {
    // QUALITY_FLOOR_SECONDS = 3600 (60 min)
    // Even though biking is >4× driving, it's under 60 min so it stays
    const candidates = [
      makeCandidate('driving', 300),  // 5 min
      makeCandidate('biking', 2400),  // 40 min (8× driving, but under floor)
      makeCandidate('walking', 3500), // 58 min (still under floor)
    ]
    const result = filterQualityTrips(candidates)
    expect(result.length).toBe(3)
  })

  test('transit sub-types count separately from each other', () => {
    const candidates = [
      makeCandidate('driving', 600),
      makeTransitCandidate(null, 1800, '2026-01-15T08:30:00Z'),        // walk+transit
      makeTransitCandidate(null, 1900, '2026-01-15T08:32:00Z'),        // walk+transit #2
      makeTransitCandidate('biking', 2000, '2026-01-15T08:34:00Z'),    // bike+transit
      makeTransitCandidate('biking', 2100, '2026-01-15T08:36:00Z'),    // bike+transit #2
    ]
    const result = filterQualityTrips(candidates)
    const walkTransit = result.filter(
      (c: any) => tripStrategy(c.trip) === 'transit',
    )
    const bikeTransit = result.filter(
      (c: any) => tripStrategy(c.trip) === 'biking+transit:access',
    )
    // Each sub-type should have up to MAX_PER_MODE (2)
    expect(walkTransit.length).toBeLessThanOrEqual(2)
    expect(bikeTransit.length).toBeLessThanOrEqual(2)
  })

  test('a lone strategy survives a full slate of better-ranked walk+transit', () => {
    /** Walk+transit on a named line, so each has its own routing signature. */
    function onLine(line: string, totalDuration: number) {
      const c = makeTransitCandidate(null, totalDuration, '2026-01-15T08:30:00Z')
      const transit = c.trip.segments.find((s: any) => s.mode === 'transit')!
      transit.details = { transitDetails: { shortName: line } }
      return c
    }

    // MAX_TRANSIT_OPTIONS (8) distinct walk+transit routings, every one faster
    // than the park-and-ride that follows them in rank order.
    const candidates: any[] = ['A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'].map(
      (line, i) => onLine(line, 1800 + i * 10),
    )
    candidates.push(makeTransitCandidate('driving', 2400, '2026-01-15T08:40:00Z'))

    const result = filterQualityTrips(candidates)
    const strategies = result.map((c: any) => tripStrategy(c.trip))
    expect(strategies).toContain('driving+transit:access')
  })

  test('strategy representatives leave walk+transit most of its lines', () => {
    function via(strategySegments: any[], line: string, totalDuration: number) {
      const c = makeTransitCandidate(null, totalDuration)
      c.trip.segments = [
        ...strategySegments,
        { mode: 'transit', duration: totalDuration - 600, details: { transitDetails: { shortName: line } } },
        { mode: 'walking', duration: 300 },
      ]
      return c
    }
    const ride = (mode: string, extra: object = {}) => ({ mode, duration: 300, ...extra })
    // Five other ways of reaching transit, every one ranked ahead of walking.
    const others = [
      via([ride('driving')], 'P', 1700),
      via([ride('biking')], 'Q', 1710),
      via([ride('biking', { ownership: 'shared' })], 'R', 1720),
      via([ride('rideshare')], 'S', 1730),
      via([ride('walking'), { ...ride('transit'), details: { transitDetails: { shortName: 'T' } } }, ride('biking')], 'U', 1740),
    ]
    const walkLines = ['A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'].map(
      (line, i) => via([ride('walking')], line, 1800 + i * 10),
    )

    const result = filterQualityTrips([...others, ...walkLines])
    const strategies: string[] = result.map((c: any) => tripStrategy(c.trip))

    expect(strategies.filter((s) => s === 'transit').length).toBe(5)
    expect(new Set(strategies).size).toBe(6)
  })
})

// ── rankByMetric (direct ranking) ──────────────────────────────────────────────────────────
