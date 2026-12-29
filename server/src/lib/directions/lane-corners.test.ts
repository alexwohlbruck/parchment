import { expect, test } from 'bun:test'
import type { LaneGeometry, RouteLanes } from '../../types/unified-routing.types'
import { repairLaneCorners } from './lane-corners'

type XY = [number, number]
const deg = 180 / (Math.PI * 6371000)
const road = (points: XY[]) => points.map(([x, y]) => ({ lng: x * deg, lat: y * deg }))
const display = (points: [number, number, number][]): LaneGeometry => ({
  coordinates: points.map(([, x, y]) => [x * deg, y * deg]),
  measures: points.map(([m]) => m),
})
const lanes: RouteLanes = {
  drivingSide: 'right', lanePlan: [], laneGeometry: null,
  ways: [{ from: 0, to: 20, osmWayId: 1, direction: 'forward', lanes: [], entryLane: null, exitLane: null }],
}

function verify(line: LaneGeometry, original: LaneGeometry) {
  expect(line.coordinates[0]).toEqual(original.coordinates[0])
  expect(line.coordinates.at(-1)).toEqual(original.coordinates.at(-1)!)
  expect(line.measures.length).toBe(line.coordinates.length)
  expect(line.measures.at(-1)).toBe(original.measures.at(-1)!)
  for (let i = 1; i < line.measures.length; i++) expect(line.measures[i]).toBeGreaterThan(line.measures[i - 1])
  return line.coordinates.map(([x, y]) => [x / deg, y / deg])
}

test('right turn from a driveway onto Hawthorne does not double back on the receiving lane', () => {
  const route = road([[0, -20], [0, 0], [20, 0]])
  const line = display([[0, 0, -20], [15, 0, -5], [20, 0, -2], [20.02, -2, -2], [23, 3, -3], [40, 20, -3]])
  const points = verify(repairLaneCorners(route, lanes, line), line)
  for (let i = 1; i < points.length; i++) {
    expect(points[i][0]).toBeGreaterThanOrEqual(points[i - 1][0])
    expect(points[i][1]).toBeGreaterThanOrEqual(points[i - 1][1])
  }
})

test('a bike lane stays continuous across a near-zero-distance offset jump at East 8th', () => {
  const route = road([[0, 0], [0, 20], [0, 40]])
  const line = display([[0, 5, 0], [17, 5, 17], [20, 5, 20], [20, 1, 20], [25, 5, 25], [40, 5, 40]])
  const points = verify(repairLaneCorners(route, lanes, line, true), line)
  for (const [x] of points) expect(x).toBeCloseTo(5)
})

test('the same bike offset jump can be folded into a single 2.5 m sample', () => {
  const route = road([[0, 0], [0, 20], [0, 40]])
  const line = display([[0, 5, 0], [17.5, 5, 17.5], [20, 1, 20], [30, 5, 30], [40, 5, 40]])
  const points = verify(repairLaneCorners(route, lanes, line, true), line)
  for (const [x] of points) expect(x).toBeCloseTo(5)
})

test('the two Torrence turns retain their stagger without reversing in the middle', () => {
  const route = road([[0, 0], [0, 20], [10, 20], [10, 40]])
  const line = display([
    [0, 0, 0], [17, 0, 17], [19, 1, 18], [21, 3, 19], [22, 4, 19],
    [22.08, 4.3, 18.5], [23, 5, 18.3], [24, 7, 19], [26, 9, 20], [30, 10, 24], [50, 10, 40],
  ])
  const points = verify(repairLaneCorners(route, lanes, line, true), line)
  expect(points.some(([x, y]) => x > 3 && x < 7 && y > 18 && y < 21)).toBeTrue()
  for (let i = 1; i < points.length; i++) expect(points[i][1]).toBeGreaterThanOrEqual(points[i - 1][1] - 0.001)
})

test('Baldwin to the greenway keeps the path bend beyond a short displaced arc', () => {
  const route = road([[0, 0], [0, 20], [7, 20], [7, 40]])
  const line = display([[0, 0, 0], [17, 0, 17], [20, 1, 19], [21, 2, 19], [21.8, 2, 20], [25, 5, 20], [27, 7, 20], [47, 7, 40]])
  const fixed = repairLaneCorners(route, lanes, line, true)
  expect(fixed).not.toBe(line)
  expect(fixed.coordinates.at(-2)).toEqual(line.coordinates.at(-2)!)
})

test('leaves actual reversals, ordinary corners, and unmapped joins alone', () => {
  const roadBack = road([[0, 0], [0, 20], [0, 0]])
  const line = display([[0, 0, 0], [20, 0, 20], [20.01, 1, 20], [40, 1, 0]])
  expect(repairLaneCorners(roadBack, lanes, line)).toBe(line)
  const route = road([[0, 0], [0, 20], [20, 20]])
  const turn = display([[0, 0, 0], [15, 0, 15], [20, 0, 20], [40, 20, 20]])
  expect(repairLaneCorners(route, lanes, turn)).toBe(turn)
  expect(repairLaneCorners(route, { ...lanes, ways: [] }, line)).toBe(line)
})
