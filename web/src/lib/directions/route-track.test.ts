import { describe, expect, test } from 'vitest'
import { cumulativeDistances, pointAlong, routeCues, routeEdges, sliceAlong, type LngLatPair } from './route-track'
import type { RouteSegment } from '@/types/routes.types'

const line: LngLatPair[] = [[0, 0], [0.01, 0], [0.02, 0]]
const distances = cumulativeDistances(line)

describe('pointAlong', () => {
  test('interpolates between vertices and clamps at the ends', () => {
    const [lng] = pointAlong(line, distances, distances[1] / 2)!
    expect(lng).toBeCloseTo(0.005, 6)
    expect(pointAlong(line, distances, 1e9)).toEqual([0.02, 0])
    expect(pointAlong(line, distances, -5)).toEqual([0, 0])
  })
})

describe('sliceAlong', () => {
  test('keeps the vertices inside the range and the interpolated ends', () => {
    const slice = sliceAlong(line, distances, distances[1] / 2, distances[2] * 0.75)
    expect(slice).toHaveLength(3)
    expect(slice[1]).toEqual([0.01, 0])
  })
})

describe('routeEdges and routeCues', () => {
  const legs: RouteSegment[] = [
    {
      mode: 'biking', geometry: [[0, 0], [0.01, 0]], distance: 1000, duration: 0,
      edges: [{ startDistance: 0, endDistance: 1000, surface: 'paved' }],
      cues: [
        { type: 'start', text: 'Head east', coordinate: [0, 0], startDistance: 0 },
        { type: 'destination', text: 'Arrive at waypoint', coordinate: [0.01, 0], startDistance: 1000 },
      ],
    },
    {
      mode: 'biking', geometry: [[0.01, 0], [0.02, 0]], distance: 1000, duration: 0,
      edges: [{ startDistance: 0, endDistance: 500, surface: 'gravel' }],
      cues: [
        { type: 'start', text: 'Head east', coordinate: [0.01, 0], startDistance: 0 },
        { type: 'turn', modifier: 'left', text: 'Turn left', coordinate: [0.015, 0], startDistance: 500 },
        { type: 'destination', text: 'Arrive', coordinate: [0.02, 0], startDistance: 1000 },
      ],
    },
  ]
  const joined: LngLatPair[] = [...legs[0].geometry, ...legs[1].geometry]
  const along = cumulativeDistances(joined)
  const legLength = along[1]

  test('offset each leg by where it starts and scale it to the drawn line', () => {
    const edges = routeEdges(legs, along)
    expect(edges[1].startDistance).toBeCloseTo(legLength, 3)
    expect(edges[1].endDistance).toBeCloseTo(legLength * 1.5, 3)
  })

  test('drop the hand-over cues between legs', () => {
    const cues = routeCues(legs, along)
    expect(cues.map(cue => cue.type)).toEqual(['start', 'turn', 'destination'])
    expect(cues[1].startDistance).toBeCloseTo(legLength * 1.5, 3)
  })

  test('are empty for routes saved without analysis', () => {
    const bare = legs.map(({ edges: _e, cues: _c, ...leg }) => leg)
    expect(routeEdges(bare, along)).toEqual([])
    expect(routeCues(bare, along)).toEqual([])
  })
})
