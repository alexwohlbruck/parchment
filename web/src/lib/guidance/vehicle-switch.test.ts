import { describe, expect, test } from 'vitest'
import { buildNavRoute, pointAt } from './nav-route'
import { rideStops, type TransitSegmentInput } from './transit-progress'
import { distanceMeters } from '@/lib/geo/geodesy'
import { polyline } from '@/test/fixtures/guidance/nav-routes'
import {
  boardedRun,
  rankCandidates,
  liveRun,
  earlierRun,
  endedAt,
  retargetedRide,
  RideObserver,
  vehicleVerdict,
  type CandidateSet,
  type RideEvidence,
  type VehicleCandidate,
} from './vehicle-switch'

const T = Date.parse('2026-10-29T12:00:00Z')
const min = (n: number) => T + n * 60_000

const walk = polyline([[0, 300]])
const ride = polyline([[90, 3000]], walk.at(-1))
const route = buildNavRoute([
  { mode: 'walking', geometry: walk },
  { mode: 'transit', geometry: ride },
])
const segment: TransitSegmentInput & { tripId: string; lineName: string; duration: number } = {
  mode: 'transit',
  tripId: 'planned',
  lineName: '3',
  startTime: new Date(min(0)),
  endTime: new Date(min(8)),
  duration: 480,
  departureStop: { id: 'S0', name: 'Board', location: ride[0] },
  intermediateStops: [
    { id: 'S1', name: 'First', location: pointAt(route, 1000), arrivalTime: new Date(min(2)).toISOString() },
    { id: 'S2', name: 'Second', location: pointAt(route, 1800), arrivalTime: new Date(min(4)).toISOString() },
    { id: 'S3', name: 'Third', location: pointAt(route, 2600), arrivalTime: new Date(min(6)).toISOString() },
  ],
  arrivalStop: { id: 'S4', name: 'Alight', location: ride.at(-1), arrivalTime: new Date(min(8)).toISOString() },
}
const stops = rideStops(route, 1, segment)
const KNOWN = ['S1', 'S2', 'S3', 'S4']

/** A run leaving `dep` minutes past the hour; a local calls everywhere two minutes apart. */
function run(tripId: string, line: string, dep: number, pattern: 'local' | 'express' = 'local'): VehicleCandidate {
  const calls = pattern === 'local'
    ? KNOWN.map((stop, i) => ({ stop, timeMs: min(dep + 2 * (i + 1)) }))
    : [{ stop: 'S2', timeMs: min(dep + 3) }, { stop: 'S4', timeMs: min(dep + 6) }]
  return { tripId, line, departureMs: min(dep), calls }
}

const evidence = (partial: Partial<RideEvidence>): RideEvidence => ({
  boardedAtMs: null, seenAtBoardMs: null, ridingSinceMs: null, stops: [], divergedBefore: null, position: null, positionMs: null, ...partial,
})

function decide(candidates: VehicleCandidate[], seen: Partial<RideEvidence>) {
  const set: CandidateSet = { candidates, known: KNOWN }
  return vehicleVerdict(rankCandidates(set, evidence(seen), 'planned', min(10)), 'S4')
}

describe('vehicleVerdict', () => {
  test('an earlier run of the planned line is taken outright', () => {
    const verdict = decide([run('earlier', '3', -4), run('planned', '3', 0)], { boardedAtMs: min(-4) + 10_000 })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'earlier' } })
  })

  test('a later run of the planned line is taken outright', () => {
    const verdict = decide([run('planned', '3', 0), run('later', '3', 6), run('last', '3', 12)], { boardedAtMs: min(6) + 20_000 })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'later' } })
  })

  test('the planned run boarded on time stays', () => {
    const verdict = decide([run('earlier', '3', -5), run('planned', '3', 0), run('later', '3', 5)], { boardedAtMs: min(0) + 15_000 })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'planned' } })
  })

  test('an interchangeable line leaving when the rider did is taken', () => {
    const verdict = decide([run('planned', '3', 0), run('two', '2', 3)], { boardedAtMs: min(3) })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'two', line: '2' } })
  })

  test('two lines leaving together that both stop for the rider take the likelier without asking', () => {
    const verdict = decide([run('planned', '3', 0), run('two', '2', 0.5), run('far', '3', 9)], { boardedAtMs: min(0.3) })
    expect(verdict).toMatchObject({ kind: 'guess', candidate: { tripId: 'planned' } })
  })

  test('two lines leaving together are asked about when one skips the rider\'s stop, likeliest first', () => {
    const short = { ...run('two', '2', 0.5), calls: run('two', '2', 0.5).calls.filter(c => c.stop !== 'S4') }
    const verdict = decide([run('planned', '3', 0), short, run('far', '3', 9)], { boardedAtMs: min(0.3) })
    expect(verdict.kind).toBe('ask')
    if (verdict.kind !== 'ask') return
    expect(verdict.options.map(o => o.candidate.tripId)).toEqual(['planned', 'two'])
  })

  test('a dwell at a stop the express skips settles on the local', () => {
    const candidates = [run('planned', '3', 0, 'express'), run('two', '2', 0.5)]
    expect(decide(candidates, { boardedAtMs: min(0.3) }).kind).toBe('guess')
    const verdict = decide(candidates, { boardedAtMs: min(0.3), stops: [{ stop: 'S1', atMs: min(2.5), dwelled: true }] })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'two' } })
  })

  test('running straight through stops settles on the express', () => {
    const candidates = [run('planned', '3', 0, 'express'), run('two', '2', 0.5)]
    const verdict = decide(candidates, {
      boardedAtMs: min(0.3),
      stops: [{ stop: 'S1', atMs: min(1.5), dwelled: false }, { stop: 'S2', atMs: min(3), dwelled: true }],
    })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'planned' } })
  })

  test('a live vehicle far from the rider is ruled out', () => {
    const here = pointAt(route, 1500)
    const far = { ...pointAt(route, 0), atMs: min(10) }
    const verdict = decide(
      [{ ...run('planned', '3', 0), position: far }, run('two', '2', 0.5)],
      { boardedAtMs: min(0.3), position: here, positionMs: min(10) },
    )
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'two' } })
  })

  test('leaving the planned path rules out runs that follow it', () => {
    const candidates = [run('planned', '3', 0), run('two', '2', 0.5, 'express')]
    const verdict = decide(candidates, { boardedAtMs: min(0.3), divergedBefore: 'S1' })
    expect(verdict).toMatchObject({ kind: 'settled', candidate: { tripId: 'two' } })
  })

  test('with no boarding fix, asks between close runs seen off the platform when only some reach the stop', () => {
    const short = { ...run('short', '5', 2), calls: [{ stop: 'S1', timeMs: min(4) }] }
    const verdict = decide([run('missed', '3', -4), short, run('planned', '3', 4)], { seenAtBoardMs: min(-1), ridingSinceMs: min(5) })
    expect(verdict.kind).toBe('ask')
    if (verdict.kind === 'ask') expect(verdict.options.map(o => o.candidate.tripId).sort()).toEqual(['planned', 'short'])
  })

  test('with no boarding fix, guesses when every run in the bracket reaches the stop', () => {
    expect(decide([run('two', '2', 2), run('planned', '3', 4)], { seenAtBoardMs: min(-1), ridingSinceMs: min(5) }).kind).toBe('guess')
  })

  test('nothing to go on keeps the plan', () => {
    expect(decide([], { boardedAtMs: min(0) })).toEqual({ kind: 'unknown' })
  })
})

describe('RideObserver', () => {
  test('reads the boarding moment and each stop as dwelled or passed', () => {
    const observer = new RideObserver(stops)
    let now = min(-1)
    const at = (s: number, speed: number) => observer.update({ s, speed, snapped: true, position: pointAt(route, s), nowMs: now })
    for (; now < min(1); now += 1000) at(300, 0)
    let s = 300
    const travel = (to: number) => {
      for (; s < to; s += 10, now += 1000) at(s, 10)
    }
    travel(1000)
    for (let i = 0; i < 15; i++, now += 1000) at(1000, 0)
    travel(2700)
    const seen = observer.evidence()
    expect(Math.abs(seen.boardedAtMs! - min(1))).toBeLessThan(5000)
    expect(seen.stops.map(o => [o.stop, o.dwelled])).toEqual([['S1', true], ['S2', false], ['S3', false]])
  })

  test('marks where the rider left the planned path', () => {
    const observer = new RideObserver(stops)
    let now = min(0)
    observer.update({ s: 300, speed: 0, snapped: true, position: pointAt(route, 300), nowMs: now })
    observer.update({ s: 400, speed: 10, snapped: true, position: pointAt(route, 400), nowMs: (now += 10_000) })
    for (let i = 0; i < 40; i++) observer.update({ s: 400, speed: 10, snapped: false, position: pointAt(route, 400), nowMs: (now += 1000) })
    expect(observer.evidence().divergedBefore).toBe('S1')
  })
})

describe('retargetedRide', () => {
  test('takes the run, its times and only the stops it calls at', () => {
    const next = retargetedRide(segment, { ...run('two', '2', 3, 'express'), color: '00933C' }, KNOWN)
    expect(next).toMatchObject({ tripId: 'two', lineName: '2', lineColor: '00933C', duration: 360 })
    expect(new Date(next.startTime!).getTime()).toBe(min(3))
    expect(new Date(next.endTime!).getTime()).toBe(min(9))
    expect(next.intermediateStops?.map(s => s.name)).toEqual(['Second'])
    expect(next.arrivalStop?.arrivalTime).toBe(new Date(min(9)).toISOString())
  })

  test('shifts stops it knows nothing about with the departure', () => {
    const next = retargetedRide(segment, { tripId: 'later', line: '3', departureMs: min(5), calls: [] }, [])
    expect(next.intermediateStops?.map(s => s.arrivalTime)).toEqual([min(7), min(9), min(11)].map(t => new Date(t).toISOString()))
    expect(new Date(next.endTime!).getTime()).toBe(min(13))
  })
})

describe('endedAt', () => {
  test('ends the ride at the stop, trimming its stops and shape there', () => {
    const short = endedAt({ ...segment, geometry: ride, distance: 3000 }, 'S2', min(5))!
    expect(short.arrivalStop).toMatchObject({ name: 'Second', arrivalTime: new Date(min(5)).toISOString() })
    expect(short.intermediateStops?.map(s => s.name)).toEqual(['First'])
    expect(new Date(short.endTime!).getTime()).toBe(min(5))
    expect(short.duration).toBe(300)
    expect(short.distance).toBeCloseTo(1500, -1)
    expect(distanceMeters(short.geometry!.at(-1)!, segment.intermediateStops![1].location!)).toBeLessThan(5)
  })

  test('a stop the ride does not pass gives nothing', () => {
    expect(endedAt({ ...segment, geometry: ride }, 'S9', min(5))).toBeNull()
  })
})

describe('liveRun', () => {
  const set = (candidates: VehicleCandidate[]): CandidateSet => ({ candidates, known: KNOWN })

  test('the booked run running late moves the wait', () => {
    expect(liveRun(segment, set([run('planned', '3', 6), run('other', '3', 0)]), min(1))?.departureMs).toBe(min(6))
  })

  test('a run within half a minute of its time, gone already, or not on the board stays put', () => {
    expect(liveRun(segment, set([{ ...run('planned', '3', 0), departureMs: min(0) + 20_000 }]), min(-5))).toBeNull()
    expect(liveRun(segment, set([run('planned', '3', 2)]), min(3))).toBeNull()
    expect(liveRun(segment, set([run('other', '3', 6)]), min(1))).toBeNull()
  })

  test('retiming carries the feed\'s delay', () => {
    const late = { ...run('planned', '3', 6), realTime: true, scheduledMs: min(0) }
    expect(retargetedRide(segment, late, KNOWN)).toMatchObject({ realTimeData: true, delay: 360 })
  })
})

describe('earlierRun', () => {
  const set = (candidates: VehicleCandidate[]): CandidateSet => ({ candidates, known: KNOWN })

  test('a rider early for the booked run takes the soonest one still catchable', () => {
    const board = set([run('gone', '3', -6), run('sooner', '3', -4), run('soon', '3', -2), run('planned', '3', 0)])
    expect(earlierRun(segment, board, min(-5), 'S4')?.tripId).toBe('sooner')
  })

  test('an earlier run that skips the alighting stop, or gets there no sooner, is not taken', () => {
    const skips = { ...run('skips', '3', -4), calls: [{ stop: 'S2', timeMs: min(-1) }] }
    const slow = { ...run('slow', '3', -4), calls: [{ stop: 'S4', timeMs: min(8) }] }
    expect(earlierRun(segment, set([skips, slow, run('planned', '3', 0)]), min(-5), 'S4')).toBeNull()
  })

  test('another line calling at the alighting stop sooner is taken', () => {
    expect(earlierRun(segment, set([run('other', '2', -3), run('planned', '3', 0)]), min(-5), 'S4')?.tripId).toBe('other')
  })

  test('without the alighting stop on the board, only the same line counts', () => {
    const board: CandidateSet = { candidates: [run('other', '2', -3), run('same', '3', -2)], known: [] }
    expect(earlierRun(segment, board, min(-5), 'S4')?.tripId).toBe('same')
  })

  test('the booked run running late lets an earlier-departing run win', () => {
    const late = { ...run('planned', '3', 6) }
    expect(earlierRun(segment, set([run('next', '3', 3), late]), min(1), 'S4')?.tripId).toBe('next')
  })
})

describe('boardedRun', () => {
  const now = Date.parse('2026-11-14T21:50:00-05:00')
  const min = 60_000

  test('aboard well before the plan has the ride leave: an earlier run', () => {
    expect(boardedRun(now + 12 * min, now, false)).toBe('earlier')
  })

  test('aboard about when planned: the plan run', () => {
    expect(boardedRun(now + min, now, false)).toBeNull()
    expect(boardedRun(now - 2 * min, now, false)).toBeNull()
  })

  test('aboard after the ride was given up as missed: a later run', () => {
    expect(boardedRun(now - 5 * min, now, true)).toBe('later')
  })
})
