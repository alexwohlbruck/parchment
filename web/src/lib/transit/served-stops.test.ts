import { describe, expect, test } from 'vitest'
import type { RouteDetailStop } from '@/types/transit.types'
import {
  pathLeavesOwnTrack,
  servedRouteStops,
  stopShapeDistances,
} from '@/lib/transit/served-stops'

const stop = (stopId: string, lng: number, lat = 0, extra: Partial<RouteDetailStop> = {}): RouteDetailStop => ({
  stopId,
  stopName: stopId,
  lat,
  lng,
  distanceAlongRoute: lng * 100_000,
  ...extra,
})
const line = [stop('a', 0), stop('b', 0.01), stop('c', 0.02), stop('d', 0.03)]
const shape: [number, number][] = [[0, 0], [0.03, 0]]
const none = { serves: new Set<string>(), skips: new Set<string>() }
const input = (over: object = {}) => ({
  stops: line,
  routeId: 'R',
  overrides: none,
  boardsRead: new Set<string>(),
  runningAt: new Map<string, Set<string>>(),
  shapeDistance: stopShapeDistances(line, shape),
  ...over,
})

describe('stopShapeDistances', () => {
  test('measures each stop to the nearest point of the shape, in metres', () => {
    const d = stopShapeDistances([stop('on', 0.01), stop('off', 0.01, 0.01)], shape)
    expect(d.get('on')).toBeCloseTo(0, 6)
    expect(d.get('off')).toBeCloseTo(1105.4, 1)
  })
  test('has nothing to say without a shape', () => {
    expect(stopShapeDistances(line, null).size).toBe(0)
    expect(stopShapeDistances(line, [[0, 0]]).size).toBe(0)
  })
})

describe('servedRouteStops', () => {
  test('with no boards read and no alerts the whole line is drawn', () => {
    expect(servedRouteStops(input())).toBe(line)
  })
  test('drops a stop whose board came back without the line, keeps unread ones', () => {
    const served = servedRouteStops(
      input({
        boardsRead: new Set(['a', 'b']),
        runningAt: new Map([['a', new Set(['R'])], ['b', new Set(['Q'])]]),
      }),
    )
    expect(served.map(s => s.stopId)).toEqual(['a', 'c', 'd'])
  })
  test('an alert can skip a stop by its parent station, and add one only between confirmed stops', () => {
    const boardsRead = new Set(['a', 'b', 'c', 'd'])
    const runningAt = new Map([
      ['a', new Set(['R'])],
      ['b', new Set<string>()],
      ['c', new Set(['R'])],
      ['d', new Set<string>()],
    ])
    const stops = [line[0], { ...line[1], parentStation: 'B' }, line[2], line[3]]
    const added = servedRouteStops(
      input({ stops, boardsRead, runningAt, overrides: { serves: new Set(['B', 'd']), skips: new Set() } }),
    )
    expect(added.map(s => s.stopId)).toEqual(['a', 'b', 'c'])
    const skipped = servedRouteStops(
      input({ stops, boardsRead, runningAt, overrides: { serves: new Set(), skips: new Set(['c']) } }),
    )
    expect(skipped.map(s => s.stopId)).toEqual(['a'])
  })
  test('a path of nothing falls back to the whole line', () => {
    expect(
      servedRouteStops(
        input({
          boardsRead: new Set(['a', 'b', 'c', 'd']),
          runningAt: new Map(line.map(s => [s.stopId, new Set<string>()])),
        }),
      ),
    ).toBe(line)
  })
})

describe('pathLeavesOwnTrack', () => {
  const distances = stopShapeDistances(line, shape)
  test('a middle skip stays on the same rails', () => {
    expect(pathLeavesOwnTrack(line, [line[0], line[2], line[3]], distances)).toBe(false)
  })
  test('an end cut short leaves track uncovered', () => {
    expect(pathLeavesOwnTrack(line, line.slice(0, 3), distances)).toBe(true)
    expect(pathLeavesOwnTrack(line, line, distances)).toBe(false)
  })
})
