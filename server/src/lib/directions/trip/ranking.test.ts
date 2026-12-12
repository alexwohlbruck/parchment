import { describe, test, expect } from 'bun:test'
import * as scoringModule from './scoring'
import * as rankingModule from './ranking'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { scoreTime } = scoringModule as any
const { applyDurationDominance, rankByMetric, scoreAndOrder } = rankingModule as any

describe('applyDurationDominance', () => {
  const cand = (durationSec: number, overall: number) => ({
    trip: { segments: [], tripStats: { totalDuration: durationSec } },
    score: { overall },
  })

  test('a slow walk drops below a fast drive despite better sub-scores', () => {
    // 102-min walk hoards perfect cost/CO2/comfort (overall 0.58); 18-min
    // drive scores 0.55. Dominance must invert them.
    const walk = cand(102 * 60, 0.58)
    const drive = cand(18 * 60, 0.55)
    ;applyDurationDominance([walk, drive])
    expect(walk.score.overall).toBeLessThan(drive.score.overall)
    // ratio 5.67 → scaled by 1.5/5.67
    expect(walk.score.overall).toBeCloseTo(0.58 * (1.5 / (102 / 18)), 5)
  })

  test('trips within the 1.5x grace keep their scores', () => {
    const a = cand(20 * 60, 0.6)
    const b = cand(28 * 60, 0.55) // 1.4× — a fair green/cheap trade-off
    ;applyDurationDominance([a, b])
    expect(a.score.overall).toBe(0.6)
    expect(b.score.overall).toBe(0.55)
  })

  test('single candidate is untouched', () => {
    const only = cand(7200, 0.5)
    ;applyDurationDominance([only])
    expect(only.score.overall).toBe(0.5)
  })

  test('a street transfer ranks behind an in-system trip a few minutes slower', () => {
    const ref = '2026-06-12T16:00:00Z'
    const trip = (durMin: number, streetTransfer = false) => ({
      segments: [{ mode: 'walking', streetTransfer }],
      tripStats: { totalDuration: durMin * 60 },
      latestEndTime: new Date(new Date(ref).getTime() + durMin * 60000).toISOString(),
    })
    const outside = scoreTime(trip(30, true), ref)
    const inside = scoreTime(trip(36), ref)
    expect(inside).toBeGreaterThan(outside)
  })

  test('cost counts as time: paid last-mile loses to free walking', () => {
    // Same transit spine; one ends with a $7.86 shared bike saving 5 min.
    // Generalized: 50min + 7.86*200s ≈ 76min vs 55min — walking wins.
    const ref = '2026-06-12T16:00:00Z'
    const trip = (durMin: number, cost?: number) => ({
      segments: [],
      tripStats: { totalDuration: durMin * 60, totalCost: cost ? { value: cost, currency: 'USD' } : undefined },
      latestEndTime: new Date(new Date(ref).getTime() + durMin * 60000).toISOString(),
    })
    const bikeshareTime = scoreTime(trip(50, 7.86), ref)
    const walkingTime = scoreTime(trip(55), ref)
    expect(walkingTime).toBeGreaterThan(bikeshareTime)

    // Dominance ranks on the same generalized axis: against a 20-min
    // fastest option the paid variant is penalized harder.
    const a = { trip: trip(50, 7.86), score: { overall: 0.5 } }
    const b = { trip: trip(55), score: { overall: 0.5 } }
    const fastest = { trip: trip(20), score: { overall: 0.7 } }
    ;applyDurationDominance([a, b, fastest])
    expect(a.score.overall).toBeLessThan(b.score.overall)
  })
})

describe('scoreAndOrder balanced', () => {
  const ref = '2026-06-12T13:16:00Z'
  const at = (min: number) => new Date(new Date(ref).getTime() + min * 60000).toISOString()
  const transit = (leaveMin: number, durMin: number) => ({
    segments: [
      { mode: 'transit', distance: 4000, startTime: at(leaveMin), endTime: at(leaveMin + durMin) },
    ],
    tripStats: { totalDuration: durMin * 60, totalTransfers: 0, totalWalkingDistance: 200 },
    earliestStartTime: at(leaveMin),
    latestEndTime: at(leaveMin + durMin),
  })

  test('a short ride two hours out ranks below rides leaving now', () => {
    const late = transit(104, 14)
    const soon = transit(11, 29)
    const ranked = scoreAndOrder({ preferredDepartureTime: ref }, [late, soon])
    expect(ranked.map((r: any) => r.trip)).toEqual([soon, late])
  })
})

describe('rankByMetric', () => {
  function makeScoredCandidate(overrides: {
    endTime?: string
    totalDuration?: number
    totalCo2?: number
    totalCost?: { value: number; currency: string }
    totalTransfers?: number
    totalWalkingDistance?: number
  }) {
    const endTime = overrides.endTime || '2026-01-15T08:10:00Z'
    return {
      trip: {
        segments: [
          {
            mode: 'walking',
            duration: overrides.totalDuration || 600,
            endTime,
            distance: 500,
          },
        ] as any,
        tripStats: {
          totalDuration: overrides.totalDuration || 600,
          totalDistance: 500,
          totalCo2: overrides.totalCo2 ?? 0,
          totalCost: overrides.totalCost,
          totalTransfers: overrides.totalTransfers ?? 0,
          totalWalkingDistance: overrides.totalWalkingDistance ?? 0,
        },
        earliestStartTime: '2026-01-15T08:00:00Z',
        latestEndTime: endTime,
        dataSources: [],
        generatedAt: '2026-01-15T08:00:00Z',
      } as any,
      score: {
        overall: 0,
        time: 0.5,
        cost: 0.5,
        comfort: 0.5,
        environmental: 0.5,
        safety: 0.5,
      },
      rank: 0,
    }
  }

  test('arrival metric: earliest arrival gets highest score', () => {
    const candidates = [
      makeScoredCandidate({ endTime: '2026-01-15T08:30:00Z' }),
      makeScoredCandidate({ endTime: '2026-01-15T08:10:00Z' }),
      makeScoredCandidate({ endTime: '2026-01-15T08:45:00Z' }),
    ]
    ;rankByMetric(candidates, (c: any) =>
      c.trip.segments.length
        ? new Date(c.trip.segments[c.trip.segments.length - 1].endTime).getTime()
        : Infinity,
    )

    // Candidate ending at 08:10 should have highest overall
    const sorted = [...candidates].sort(
      (a, b) => b.score.overall - a.score.overall,
    )
    expect(
      new Date(sorted[0].trip.segments[0].endTime).getTime(),
    ).toBeLessThanOrEqual(
      new Date(sorted[1].trip.segments[0].endTime).getTime(),
    )
  })

  test('co2 metric: lowest emissions gets highest score', () => {
    const candidates = [
      makeScoredCandidate({ totalCo2: 500 }),
      makeScoredCandidate({ totalCo2: 0 }),
      makeScoredCandidate({ totalCo2: 200 }),
    ]
    ;rankByMetric(candidates, (c: any) => c.trip.tripStats.totalCo2 ?? 0)

    const sorted = [...candidates].sort(
      (a, b) => b.score.overall - a.score.overall,
    )
    expect(sorted[0].trip.tripStats.totalCo2).toBe(0)
    expect(sorted[2].trip.tripStats.totalCo2).toBe(500)
  })

  test('transfers metric: fewest transfers gets highest score', () => {
    const candidates = [
      makeScoredCandidate({ totalTransfers: 2 }),
      makeScoredCandidate({ totalTransfers: 0 }),
      makeScoredCandidate({ totalTransfers: 1 }),
    ]
    ;rankByMetric(candidates, (c: any) => c.trip.tripStats.totalTransfers ?? 0)

    const sorted = [...candidates].sort(
      (a, b) => b.score.overall - a.score.overall,
    )
    expect(sorted[0].trip.tripStats.totalTransfers).toBe(0)
    expect(sorted[2].trip.tripStats.totalTransfers).toBe(2)
  })

  test('walking metric: least walking gets highest score', () => {
    const candidates = [
      makeScoredCandidate({ totalWalkingDistance: 1000 }),
      makeScoredCandidate({ totalWalkingDistance: 100 }),
      makeScoredCandidate({ totalWalkingDistance: 500 }),
    ]
    ;rankByMetric(candidates, (c: any) => c.trip.tripStats.totalWalkingDistance ?? 0)

    const sorted = [...candidates].sort(
      (a, b) => b.score.overall - a.score.overall,
    )
    expect(sorted[0].trip.tripStats.totalWalkingDistance).toBe(100)
    expect(sorted[2].trip.tripStats.totalWalkingDistance).toBe(1000)
  })

  test('all-equal values: all candidates get primary score of 1', () => {
    const candidates = [
      makeScoredCandidate({ totalCo2: 100 }),
      makeScoredCandidate({ totalCo2: 100 }),
      makeScoredCandidate({ totalCo2: 100 }),
    ]
    ;rankByMetric(candidates, (c: any) => c.trip.tripStats.totalCo2 ?? 0)

    // When range is 0, all get primary = 1
    for (const c of candidates) {
      expect(c.score.overall).toBeGreaterThan(0.99)
    }
  })

  test('empty candidates array is a no-op', () => {
    const candidates: any[] = []
    ;rankByMetric(candidates, (c: any) =>
      c.trip.segments.length
        ? new Date(c.trip.segments[c.trip.segments.length - 1].endTime).getTime()
        : Infinity,
    )
    expect(candidates.length).toBe(0)
  })
})

// ── Segment planners ────────────────────────────────────────────────────────
