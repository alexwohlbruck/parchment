import { describe, test, expect } from 'bun:test'
import { boardingCandidates, earliestDeparture, latestDeparture, sampleStops, withPositions, type BoardDeparture } from './boarding-candidates'

const T = Date.parse('2026-10-15T19:00:00Z')
const at = (min: number) => new Date(T + min * 60_000).toISOString()
const run = (tripId: string, shortName: string, min: number, directionId = '0'): BoardDeparture => ({
  tripId,
  route: { id: shortName, shortName },
  directionId,
  departureTime: at(min),
})

const later = (calls: Record<string, [string, number][]>) =>
  Object.entries(calls).map(([stopId, runs]) => ({
    stopId,
    boards: [{ departures: runs.map(([tripId, min]) => run(tripId, '?', min)) }],
  }))

describe('boardingCandidates', () => {
  test('keeps interchangeable runs inside the window, in departure order', () => {
    const board = [{ departures: [run('t-early', '3', -12), run('t1', '3', -4), run('t2', '2', 1), run('t3', '3', 0), run('t-late', '3', 25)] }]
    const out = boardingCandidates({ board, later: later({ B: [] }), plannedMs: T, routes: ['2', '3'] })
    expect(out.map((c) => c.tripId)).toEqual(['t1', 't3', 't2'])
  })

  test('reaches back to fromMs for a rider running early', () => {
    const board = [{ departures: [run('t-early', '3', -12), run('t3', '3', 0)] }]
    const out = boardingCandidates({ board, later: later({ B: [] }), plannedMs: T, fromMs: T - 15 * 60_000, routes: ['3'] })
    expect(out.map((c) => c.tripId)).toEqual(['t-early', 't3'])
  })

  test('reaches on to toMs for a rider choosing a later run', () => {
    const board = [{ departures: [run('t3', '3', 0), run('t-later', '3', 22), run('t-past', '3', 70)] }]
    const out = boardingCandidates({ board, later: later({ B: [] }), plannedMs: T, toMs: T + 60 * 60_000, routes: ['3'] })
    expect(out.map((c) => c.tripId)).toEqual(['t3', 't-later'])
  })

  test('drops interchangeable runs heading the other way', () => {
    const board = [{ departures: [run('t1', '3', 0), run('t2', '3', 2, '1')] }]
    const out = boardingCandidates({ board, later: later({ B: [] }), plannedMs: T, routes: ['3'], directionId: '0' })
    expect(out.map((c) => c.tripId)).toEqual(['t1'])
  })

  test('adds another route when it reaches the alighting stop or shares the next stop', () => {
    const board = [{ departures: [run('t1', '3', 0), run('bus', 'B44', 2), run('short', '5', 3), run('away', 'Q', 4)] }]
    const out = boardingCandidates({
      board,
      later: later({ NEXT: [['t1', 3], ['short', 6]], MID: [['t1', 6], ['away', 8]], ALIGHT: [['bus', 12], ['t1', 10]] }),
      plannedMs: T,
      routes: ['3'],
    })
    expect(out.map((c) => c.tripId)).toEqual(['t1', 'bus', 'short'])
  })

  test('lists the later stops each run calls at, so an express can be told from a local', () => {
    const board = [{ departures: [run('local', '1', 0), run('express', '2', 1)] }]
    const out = boardingCandidates({
      board,
      later: later({ A: [['local', 2]], B: [['local', 4], ['express', 3]], C: [['local', 6], ['express', 5]] }),
      plannedMs: T,
      routes: ['1', '2'],
    })
    expect(out.find((c) => c.tripId === 'local')!.calls.map((c) => c.stopId)).toEqual(['A', 'B', 'C'])
    expect(out.find((c) => c.tripId === 'express')!.calls).toEqual([
      { stopId: 'B', time: at(3) },
      { stopId: 'C', time: at(5) },
    ])
  })

  test('follows a realtime-only run whose id carries each stop\'s own time', () => {
    const board = [{ departures: [run('20261124_05:02_5_140450_D..S:20261123', 'D', 0, '0')] }]
    const out = boardingCandidates({
      board,
      later: later({ NEXT: [['20261124_05:10_5_140450_D..S:20261123', 8]] }),
      plannedMs: T,
      routes: ['D'],
      directionId: '1',
    })
    expect(out.map((c) => c.calls)).toEqual([[{ stopId: 'NEXT', time: at(8) }]])
  })

  test('ignores a call timed before the run leaves, which is another day or direction', () => {
    const board = [{ departures: [run('t1', '3', 0)] }]
    const out = boardingCandidates({ board, later: later({ B: [['t1', -5]] }), plannedMs: T, routes: ['3'] })
    expect(out[0].calls).toEqual([])
  })
})

describe('positions', () => {
  test('attaches the live position of the matching run', () => {
    const [candidate] = boardingCandidates({ board: [{ departures: [run('20261015_19:00_5_A1', '3', 0)] }], later: [], plannedMs: T, routes: ['3'] })
    const [placed] = withPositions([candidate], [{ tripId: '5_A1', position: { lat: 1, lng: 2 }, timestamp: at(1) }])
    expect(placed.position).toEqual({ lat: 1, lng: 2, at: at(1) })
  })

  test('keeps the stop and status of a subway train placed by them, marked as estimated', () => {
    const [candidate] = boardingCandidates({ board: [{ departures: [run('5_A1', '3', 0)] }], later: [], plannedMs: T, routes: ['3'] })
    const vehicle = { tripId: '5_A1', position: { lat: 1, lng: 2 }, timestamp: at(1), stopId: '5_631S', stopStatus: 'IN_TRANSIT_TO' as const, estimated: true }
    expect(withPositions([candidate], [vehicle])[0].position).toEqual({ lat: 1, lng: 2, at: at(1), stopId: '5_631S', status: 'IN_TRANSIT_TO', estimated: true })
  })
})

describe('sampleStops', () => {
  test('always keeps the alighting stop', () => {
    const stops = Array.from({ length: 20 }, (_, i) => i)
    const sampled = sampleStops(stops, 5)
    expect(sampled).toHaveLength(5)
    expect(sampled.at(-1)).toBe(19)
    expect(sampled[0]).toBe(0)
  })

  test('keeps the stops just before the alighting one, where a line may split off', () => {
    const stops = Array.from({ length: 30 }, (_, i) => i)
    const sampled = sampleStops(stops, 10)
    expect(sampled).toHaveLength(10)
    expect(sampled.slice(-4)).toEqual([26, 27, 28, 29])
    expect(new Set(sampled).size).toBe(10)
  })
})

describe('latestDeparture', () => {
  test('looks further ahead only when asked, and never past the cap', () => {
    expect(latestDeparture(T)).toBe(T + 20 * 60_000)
    expect(latestDeparture(T, T + 10 * 60_000)).toBe(T + 20 * 60_000)
    expect(latestDeparture(T, T + 40 * 60_000)).toBe(T + 40 * 60_000)
    expect(latestDeparture(T, T + 120 * 60_000)).toBe(T + 60 * 60_000)
  })
})

describe('earliestDeparture', () => {
  test('looks back further only for a rider who can make an earlier run, and never past the cap', () => {
    expect(earliestDeparture(T)).toBe(T - 10 * 60_000)
    expect(earliestDeparture(T, T - 5 * 60_000)).toBe(T - 10 * 60_000)
    expect(earliestDeparture(T, T - 20 * 60_000)).toBe(T - 20 * 60_000)
    expect(earliestDeparture(T, T - 90 * 60_000)).toBe(T - 30 * 60_000)
  })
})
