import { describe, expect, test } from 'bun:test'
import { centerApproaches, laneMeasures } from './lane-approach'
import { oppositeRequest, withDividerLine } from './lane-divider'
import { lanesRequest } from './route-lanes'
import type { LaneGeometry, RouteLaneWay, RouteLanes, RouteLanesRequest } from '../../types/unified-routing.types'

const east = 111320
const north = Math.PI * 6371000 / 180
const line: LaneGeometry = { coordinates: [[-1.65 / east, 0], [-1.65 / east, 100 / north]], measures: [0, 100] }
const request: RouteLanesRequest = { coordinates: [[0, 0], [0, 100 / north]], profile: 'car', ways: [], maneuvers: [] }
function way(offsets: number[], reverse = false): RouteLaneWay {
  return {
    from: 0, to: 100, osmWayId: 101, direction: reverse ? 'backward' : 'forward', entryLane: 1, exitLane: 1,
    lanes: offsets.map((offset, i) => ({ index: i + 1, width: 3.3, turns: [], offset, bus: false, bike: false })),
  }
}
function route(way: RouteLaneWay, drivingSide: RouteLanes['drivingSide'] = 'right'): RouteLanes {
  return { drivingSide, laneGeometry: line, lanePlan: [], ways: [way] }
}

describe('two-way lane placement', () => {
  test('Hawthorne left turn stays in the recommended lane on the divider map', () => {
    const own = route(way([-1.65, 1.65, 4.95]))
    const reverse = route(way([4.95], true))
    const result = withDividerLine(line, own, reverse)
    expect(result.dividerCoordinates![0][0] * east).toBeCloseTo(1.65)
    expect(result.coordinates).toEqual(line.coordinates)
    expect(result.measures).toEqual(line.measures)
    const back = { ...line, coordinates: line.coordinates.map(([, y]): [number, number] => [4.95 / east, y]) }
    expect(withDividerLine(back, reverse, own).dividerCoordinates![0][0] * east).toBeCloseTo(1.65)
  })

  test('mirrors the divider in left-hand traffic', () => {
    const own = route(way([-4.95, -1.65, 1.65]), 'left')
    const other = route(way([-4.95], true), 'left')
    const p = { ...line, coordinates: line.coordinates.map(([, y]): [number, number] => [1.65 / east, y]) }
    expect(withDividerLine(p, own, other).dividerCoordinates![0][0] * east).toBeCloseTo(-1.65)
  })

  test('never infers a divider from a one-way, centre lane, or inconsistent placement', () => {
    for (const offsets of [[0], [-1.65, 1.65], [-3.3, 0, 3.3], [1.65, 4.95], [0.45, 3.75]]) {
      expect(oppositeRequest(request, route(way(offsets)))).toBeNull()
    }
    const own = route(way([-1.65, 1.65, 4.95]))
    expect(oppositeRequest(request, own)?.profile).toBe('bike')
    for (const other of [way([], true), way([4.95]), way([8.25], true), way([4.8], true)]) {
      expect(withDividerLine(line, own, route(other))).toBe(line)
    }
  })

  test('bike paint moves with the motor lanes and stays outside the outermost lane', () => {
    const w = way([-1.65, 1.65, 4.95])
    w.lanes.push({ index: 4, width: 1.6, turns: [], offset: 7.4, bike: true, bus: false })
    const bike = { ...line, coordinates: line.coordinates.map(([, y]): [number, number] => [7.4 / east, y]) }
    expect(withDividerLine(bike, route(w), route(way([4.95], true))).dividerCoordinates![0][0] * east).toBeCloseTo(10.7)
  })

  test('snaps decimetre way joins to the actual route vertex', () => {
    const geometry = [0, 66.796, 100].map(s => ({ lat: s / north, lng: 0 }))
    const request = lanesRequest({ mode: 'driving', geometry, edgeSegments: [
      { startDistance: 0, endDistance: 66.8, osmWayId: 5 }, { startDistance: 66.8, endDistance: 100, osmWayId: 6 },
    ] })!
    expect(request.ways[0].to).toBeCloseTo(66.796, 7)
    expect(request.ways[1].from).toEqual(laneMeasures(geometry)[1])
  })

  test('starts changing lanes before the turn arrows only when matching lanes already exist', () => {
    const geometry = [0, 65, 100].map(s => ({ lat: s / north, lng: 0 }))
    const prior = { ...way([-1.65, 1.65, 4.95]), to: 65, entryLane: 2, exitLane: 2 }
    const approach = { ...way([-1.65, 1.65, 4.95]), from: 65, entryLane: 2, exitLane: 1 }
    const data = route(prior)
    data.ways = [prior, approach]
    data.lanePlan = [{ maneuver: 1, distance: 100, lanes: [0, 1, 2].map(i => ({ turns: [], valid: i === 0, recommended: i === 0 })) }]
    const measures = [0, 65, 83, 100]
    const original = { measures, coordinates: measures.map((s): [number, number] => [(s < 83 ? 1.65 : -1.65) / east, s / north]) }
    const result = centerApproaches(geometry, data, original)
    expect(result.coordinates[result.measures.indexOf(66)][0] * east).toBeCloseTo(-1.65)
    prior.lanes[0].bus = true
    expect(centerApproaches(geometry, data, original)).toBe(original)
  })
})

test('taper knots and original samples at the same distance produce one vertex', () => {
  const approach = { ...way([-1.65, 1.65, 4.95]), from: 58.32, to: 74.32 }
  const measures = [0, 60.32000000000001, 70.31999999999999, 100]
  const line: LaneGeometry = { measures, coordinates: measures.map(s => [0, s / north]) }
  const result = withDividerLine(line, route(approach), route(way([4.95], true)))
  expect(result.measures[0]).toBe(0)
  expect(result.measures.at(-1)).toBe(100)
  expect(result.dividerCoordinates?.length).toBe(result.measures.length)
  for (let i = 1; i < result.measures.length; i++) expect(result.measures[i] - result.measures[i - 1]).toBeGreaterThan(0.001)
})
